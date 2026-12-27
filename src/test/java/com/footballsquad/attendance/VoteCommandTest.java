package com.footballsquad.attendance;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VoteCommandTest {

    private final UUID matchId = UUID.randomUUID();
    private final UUID playerId = UUID.randomUUID();

    @Test
    void shouldAcceptValidCommand() {
        var command = new VoteCommand(matchId, playerId, AttendanceStatus.GOING);

        assertThat(command.matchId()).isEqualTo(matchId);
        assertThat(command.playerId()).isEqualTo(playerId);
        assertThat(command.status()).isEqualTo(AttendanceStatus.GOING);
    }

    @Test
    void shouldRejectNullMatchId() {
        assertThatThrownBy(() -> new VoteCommand(null, playerId, AttendanceStatus.GOING))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("matchId must not be null");
    }

    @Test
    void shouldRejectNullPlayerId() {
        assertThatThrownBy(() -> new VoteCommand(matchId, null, AttendanceStatus.GOING))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("playerId must not be null");
    }

    @Test
    void shouldRejectNullStatus() {
        assertThatThrownBy(() -> new VoteCommand(matchId, playerId, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("status must not be null");
    }
}
