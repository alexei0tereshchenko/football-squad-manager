package com.footballsquad.squad;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.MatchNotFoundException;
import com.footballsquad.match.MatchService;
import com.footballsquad.rating.CreateRatingCommand;
import com.footballsquad.rating.RatingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
class SquadServiceTest {

    @Autowired SquadService squadService;
    @Autowired MatchService matchService;
    @Autowired RatingService ratingService;

    private UUID createMatch() {
        return createMatch(10);
    }

    private UUID createMatch(Integer maxPlayers) {
        return matchService.create(new CreateMatchCommand(
                LocalDateTime.now().plusDays(1), "Pitch 1", maxPlayers)).id();
    }

    private void rateOutfield(UUID matchId, UUID playerId, UUID raterId, int score) {
        ratingService.submit(new CreateRatingCommand(matchId, playerId, raterId, score, score, score, null, null));
    }

    @Test
    void shouldCreateSquadAndPublishEvent(Scenario scenario) {
        var matchId = createMatch();
        var players = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var publishedEvent = new AtomicReference<SquadCreatedEvent>();

        scenario.stimulate(() -> squadService.create(new CreateSquadCommand(matchId, players)))
                .andWaitForEventOfType(SquadCreatedEvent.class)
                .matching(e -> e.matchId().equals(matchId))
                .toArriveAndVerify(publishedEvent::set);

        var saved = squadService.findByMatchId(matchId);
        assertThat(saved).isPresent();
        var squad = saved.get();
        assertThat(squad.teamA()).hasSize(2);
        assertThat(squad.teamB()).hasSize(2);

        var event = publishedEvent.get();
        assertThat(event).isNotNull();
        assertThat(event.squadId()).isNotNull().isEqualTo(squad.id());
        assertThat(event.matchId()).isEqualTo(matchId);
        assertThat(event.teamA()).containsExactly(squad.teamA().toArray(UUID[]::new));
        assertThat(event.teamB()).containsExactly(squad.teamB().toArray(UUID[]::new));
    }

    @Test
    void shouldBalanceByRatings() {
        var matchId = createMatch();
        var p1 = UUID.randomUUID();
        var p2 = UUID.randomUUID();
        var p3 = UUID.randomUUID();
        var p4 = UUID.randomUUID();
        var rater = UUID.randomUUID();
        rateOutfield(matchId, p1, rater, 10);
        rateOutfield(matchId, p2, rater, 8);
        rateOutfield(matchId, p3, rater, 6);
        rateOutfield(matchId, p4, rater, 4);

        var squad = squadService.create(new CreateSquadCommand(matchId, List.of(p1, p2, p3, p4)));

        var ratings = Map.of(p1, 10.0, p2, 8.0, p3, 6.0, p4, 4.0);
        double sumA = squad.teamA().stream().mapToDouble(ratings::get).sum();
        double sumB = squad.teamB().stream().mapToDouble(ratings::get).sum();
        assertThat(sumA).isEqualTo(sumB);
        assertThat(squad.teamA()).hasSize(2);
        assertThat(squad.teamB()).hasSize(2);
    }

    @Test
    void shouldUseDefaultRatingWhenNoRatings() {
        var matchId = createMatch();
        var players = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        var squad = squadService.create(new CreateSquadCommand(matchId, players));

        assertThat(Math.abs(squad.teamA().size() - squad.teamB().size())).isLessThanOrEqualTo(1);
    }

    @Test
    void shouldRejectDuplicateSquadForSameMatch() {
        var matchId = createMatch();
        var players = List.of(UUID.randomUUID(), UUID.randomUUID());
        squadService.create(new CreateSquadCommand(matchId, players));

        assertThatThrownBy(() -> squadService.create(new CreateSquadCommand(matchId, players)))
                .isInstanceOf(SquadAlreadyExistsException.class);
    }

    @Test
    void shouldRejectSquadForCancelledMatch() {
        var matchId = createMatch();
        matchService.cancel(matchId, "not enough players");
        var players = List.of(UUID.randomUUID(), UUID.randomUUID());

        assertThatThrownBy(() -> squadService.create(new CreateSquadCommand(matchId, players)))
                .isInstanceOf(CannotCreateSquadForCancelledMatchException.class);
    }

    @Test
    void shouldRejectUnknownMatch() {
        var command = new CreateSquadCommand(UUID.randomUUID(),
                List.of(UUID.randomUUID(), UUID.randomUUID()));

        assertThatThrownBy(() -> squadService.create(command))
                .isInstanceOf(MatchNotFoundException.class);
    }

    @Test
    void shouldPersistAndFindByMatchId() {
        var matchId = createMatch();
        var players = List.of(UUID.randomUUID(), UUID.randomUUID());
        var created = squadService.create(new CreateSquadCommand(matchId, players));

        var found = squadService.findByMatchId(matchId);
        assertThat(found).isPresent();
        assertThat(found.get().id()).isEqualTo(created.id());
    }

    @Test
    void shouldRejectNullCommand() {
        assertThatThrownBy(() -> squadService.create(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectTooManyPlayers() {
        var matchId = createMatch(4);
        var players = IntStream.range(0, 5)
                .mapToObj(i -> UUID.randomUUID())
                .toList();

        assertThatThrownBy(() -> squadService.create(new CreateSquadCommand(matchId, players)))
                .isInstanceOf(SquadExceedsMatchCapacityException.class)
                .hasMessageContaining("capacity 4")
                .hasMessageContaining("size 5");
    }

    @Test
    void shouldAllowExactlyMaxPlayers() {
        var matchId = createMatch(4);
        var players = IntStream.range(0, 4)
                .mapToObj(i -> UUID.randomUUID())
                .toList();

        var squad = squadService.create(new CreateSquadCommand(matchId, players));

        assertThat(squad.teamA().size() + squad.teamB().size()).isEqualTo(4);
    }

    @Test
    void shouldAllowAnyCountWhenMaxPlayersIsNull() {
        var matchId = createMatch(null);
        var players = IntStream.range(0, 20)
                .mapToObj(i -> UUID.randomUUID())
                .toList();

        var squad = squadService.create(new CreateSquadCommand(matchId, players));

        assertThat(squad.teamA().size() + squad.teamB().size()).isEqualTo(20);
    }

    @Test
    void shouldUseGoalkeepingAverageWhenOutfieldIsEmpty() {
        var matchId = createMatch(4);
        var p1 = UUID.randomUUID();
        var p2 = UUID.randomUUID();
        var p3 = UUID.randomUUID();
        var p4 = UUID.randomUUID();
        var rater = UUID.randomUUID();
        rateOutfield(matchId, p1, rater, 10);
        rateOutfield(matchId, p2, rater, 8);
        rateOutfield(matchId, p4, rater, 7);
        ratingService.submit(new CreateRatingCommand(
                matchId, p3, rater, null, null, null, 9, null));

        var squad = squadService.create(new CreateSquadCommand(matchId, List.of(p1, p2, p3, p4)));

        assertThat(squad.teamB()).contains(p3);
        assertThat(squad.teamA()).doesNotContain(p3);

        var effectiveRatings = Map.of(p1, 10.0, p2, 8.0, p3, 9.0, p4, 7.0);
        double sumA = squad.teamA().stream().mapToDouble(effectiveRatings::get).sum();
        double sumB = squad.teamB().stream().mapToDouble(effectiveRatings::get).sum();
        assertThat(sumA).isEqualTo(sumB);
    }
}