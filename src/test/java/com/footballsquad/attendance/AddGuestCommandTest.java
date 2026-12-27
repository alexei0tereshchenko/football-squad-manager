package com.footballsquad.attendance;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AddGuestCommandTest {

    private final UUID matchId = UUID.randomUUID();
    private final UUID inviterPlayerId = UUID.randomUUID();

    @Test
    void shouldAcceptValidCommand() {
        var command = new AddGuestCommand(matchId, inviterPlayerId, "Alex");

        assertThat(command.matchId()).isEqualTo(matchId);
        assertThat(command.inviterPlayerId()).isEqualTo(inviterPlayerId);
        assertThat(command.name()).isEqualTo("Alex");
    }

    @Test
    void shouldRejectNullMatchId() {
        assertThatThrownBy(() -> new AddGuestCommand(null, inviterPlayerId, "Alex"))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("matchId must not be null");
    }

    @Test
    void shouldRejectNullInviterPlayerId() {
        assertThatThrownBy(() -> new AddGuestCommand(matchId, null, "Alex"))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("inviterPlayerId must not be null");
    }

    @Test
    void shouldRejectNullName() {
        assertThatThrownBy(() -> new AddGuestCommand(matchId, inviterPlayerId, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("name must not be null");
    }

    @Test
    void shouldRejectBlankName() {
        assertThatThrownBy(() -> new AddGuestCommand(matchId, inviterPlayerId, "   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("name must not be blank");
    }

    @Test
    void shouldTrimName() {
        var command = new AddGuestCommand(matchId, inviterPlayerId, "  Alex  ");

        assertThat(command.name()).isEqualTo("Alex");
    }

    @Test
    void shouldRejectNameExceedingMaxLength() {
        assertThat(new AddGuestCommand(matchId, inviterPlayerId, "a".repeat(255)).name())
                .hasSize(255);
        assertThatThrownBy(() -> new AddGuestCommand(
                matchId, inviterPlayerId, "a".repeat(256)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("name must not exceed 255 characters");
    }
}
