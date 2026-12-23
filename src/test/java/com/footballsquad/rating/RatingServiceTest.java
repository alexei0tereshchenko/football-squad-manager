package com.footballsquad.rating;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.MatchNotFoundException;
import com.footballsquad.match.MatchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
class RatingServiceTest {

    @Autowired RatingService ratingService;
    @Autowired MatchService matchService;

    private UUID createMatch() {
        return matchService.create(new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
    }

    @Test
    void shouldSubmitOutfieldRatingAndPublishEvent(Scenario scenario) {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        var raterId = UUID.randomUUID();
        var command = new CreateRatingCommand(matchId, playerId, raterId, 8, 7, 6, null, "solid");

        scenario.stimulate(() -> ratingService.submit(command))
                .andWaitForEventOfType(RatingSubmittedEvent.class)
                .matching(e -> e.matchId().equals(matchId)
                        && e.playerId().equals(playerId)
                        && e.raterId().equals(raterId))
                .toArrive();
    }

    @Test
    void shouldSubmitGoalkeepingRatingAndPublishEvent(Scenario scenario) {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        var raterId = UUID.randomUUID();
        var command = new CreateRatingCommand(matchId, playerId, raterId, null, null, null, 9, "great saves");

        scenario.stimulate(() -> ratingService.submit(command))
                .andWaitForEventOfType(RatingSubmittedEvent.class)
                .matching(e -> e.goalkeeping().equals(9) && e.finishing() == null)
                .toArrive();
    }

    @Test
    void shouldUpdateExistingRatingAndPublishUpdatedEvent(Scenario scenario) {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        var raterId = UUID.randomUUID();
        ratingService.submit(new CreateRatingCommand(matchId, playerId, raterId, 6, 6, 6, null, "first"));

        scenario.stimulate(() -> ratingService.submit(
                        new CreateRatingCommand(matchId, playerId, raterId, 9, 8, 7, null, "second")))
                .andWaitForEventOfType(RatingUpdatedEvent.class)
                .matching(e -> e.matchId().equals(matchId) && e.playerId().equals(playerId) && e.raterId().equals(raterId))
                .toArrive();

        var ratings = ratingService.findByMatchId(matchId);
        assertThat(ratings).hasSize(1);
        assertThat(ratings.get(0).finishing()).isEqualTo(9);
    }

    @Test
    void shouldAllowDifferentRatersForSamePlayerInSameMatch() {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        var raterA = UUID.randomUUID();
        var raterB = UUID.randomUUID();

        ratingService.submit(new CreateRatingCommand(matchId, playerId, raterA, 8, 7, 6, null, "A"));
        ratingService.submit(new CreateRatingCommand(matchId, playerId, raterB, 9, 8, 7, null, "B"));

        var ratings = ratingService.findByMatchId(matchId);
        assertThat(ratings).hasSize(2);
        assertThat(ratings).extracting(Rating::raterId).containsExactlyInAnyOrder(raterA, raterB);
    }

    @Test
    void shouldFindRatingsByPlayer() {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        var raterId = UUID.randomUUID();
        ratingService.submit(new CreateRatingCommand(matchId, playerId, raterId, 8, 7, 6, null, null));

        var ratings = ratingService.findByPlayerId(playerId);
        assertThat(ratings).hasSize(1);
        assertThat(ratings.get(0).matchId()).isEqualTo(matchId);
    }

    @Test
    void shouldAverageOutfieldForPlayer() {
        var match1 = createMatch();
        var match2 = createMatch();
        var playerId = UUID.randomUUID();
        var raterId = UUID.randomUUID();

        ratingService.submit(new CreateRatingCommand(match1, playerId, raterId, 10, 10, 10, null, null));
        ratingService.submit(new CreateRatingCommand(match2, playerId, raterId, 2, 2, 2, null, null));

        // outfield values: 10,10,10,2,2,2 → 36/6 = 6.0
        assertThat(ratingService.averageOutfieldForPlayer(playerId)).contains(6.0);
    }

    @Test
    void shouldAverageGoalkeepingForPlayer() {
        var match1 = createMatch();
        var match2 = createMatch();
        var playerId = UUID.randomUUID();
        var raterId = UUID.randomUUID();

        ratingService.submit(new CreateRatingCommand(match1, playerId, raterId, null, null, null, 8, null));
        ratingService.submit(new CreateRatingCommand(match2, playerId, raterId, null, null, null, 6, null));

        assertThat(ratingService.averageGoalkeepingForPlayer(playerId)).contains(7.0);
    }

    @Test
    void shouldReturnEmptyAverageWhenNoRatingsOfThatType() {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        var raterId = UUID.randomUUID();
        ratingService.submit(new CreateRatingCommand(matchId, playerId, raterId, 8, 7, 6, null, null));

        assertThat(ratingService.averageGoalkeepingForPlayer(playerId)).isEmpty();
    }

    @Test
    void shouldRejectRatingForUnknownMatch() {
        var command = new CreateRatingCommand(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                8, 7, 6, null, null);
        assertThatThrownBy(() -> ratingService.submit(command))
                .isInstanceOf(MatchNotFoundException.class);
    }

    @Test
    void shouldRejectRatingForCancelledMatch() {
        var matchId = createMatch();
        matchService.cancel(matchId, "not enough players");
        var command = new CreateRatingCommand(matchId, UUID.randomUUID(), UUID.randomUUID(),
                8, 7, 6, null, null);

        assertThatThrownBy(() -> ratingService.submit(command))
                .isInstanceOf(CannotRateCancelledMatchException.class);
    }
}