package com.footballsquad.squad;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CreateSquadCommandTest {

    private final UUID matchId = UUID.randomUUID();
    private final UUID p1 = UUID.randomUUID();
    private final UUID p2 = UUID.randomUUID();
    private final UUID p3 = UUID.randomUUID();

    @Test
    void shouldAcceptValidCommand() {
        var command = new CreateSquadCommand(matchId, List.of(p1, p2));

        assertThat(command.matchId()).isEqualTo(matchId);
        assertThat(command.playerIds()).containsExactly(p1, p2);
    }

    @Test
    void shouldRejectNullMatchId() {
        assertThatThrownBy(() -> new CreateSquadCommand(null, List.of(p1, p2)))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectNullPlayerIds() {
        assertThatThrownBy(() -> new CreateSquadCommand(matchId, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectLessThanTwoPlayers() {
        assertThatThrownBy(() -> new CreateSquadCommand(matchId, List.of(p1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateSquadCommand(matchId, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNullPlayerElement() {
        assertThatThrownBy(() -> new CreateSquadCommand(matchId, Arrays.asList(p1, null)))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectDuplicatePlayers() {
        assertThatThrownBy(() -> new CreateSquadCommand(matchId, List.of(p1, p1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldDefensivelyCopyPlayerIds() {
        var players = new ArrayList<>(List.of(p1, p2));
        var command = new CreateSquadCommand(matchId, players);

        players.add(p3);

        assertThat(command.playerIds()).containsExactly(p1, p2);
    }
}
