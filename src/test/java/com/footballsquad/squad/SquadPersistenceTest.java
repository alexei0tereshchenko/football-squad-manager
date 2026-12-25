package com.footballsquad.squad;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.MatchService;
import com.footballsquad.rating.CreateRatingCommand;
import com.footballsquad.rating.RatingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
class SquadPersistenceTest {

    @Autowired SquadService squadService;
    @Autowired MatchService matchService;
    @Autowired RatingService ratingService;

    private void rateOutfield(UUID matchId, UUID playerId, UUID raterId, int score) {
        ratingService.submit(new CreateRatingCommand(matchId, playerId, raterId, score, score, score, null, null));
    }

    @Test
    void shouldPreserveTeamOrderAfterReload() {
        var matchId = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
        var p1 = UUID.randomUUID();
        var p2 = UUID.randomUUID();
        var p3 = UUID.randomUUID();
        var p4 = UUID.randomUUID();
        var raterId = UUID.randomUUID();
        rateOutfield(matchId, p1, raterId, 10);
        rateOutfield(matchId, p2, raterId, 8);
        rateOutfield(matchId, p3, raterId, 6);
        rateOutfield(matchId, p4, raterId, 4);

        var created = squadService.create(new CreateSquadCommand(matchId, List.of(p1, p2, p3, p4)));

        assertThat(created.teamA()).containsExactly(p1, p4);
        assertThat(created.teamB()).containsExactly(p2, p3);

        var reloaded = squadService.findByMatchId(matchId).orElseThrow();

        assertThat(reloaded.teamA()).containsExactly(created.teamA().toArray(UUID[]::new));
        assertThat(reloaded.teamB()).containsExactly(created.teamB().toArray(UUID[]::new));
    }
}
