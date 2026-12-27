package com.footballsquad.attendance;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GuestTest {

    private final UUID id = UUID.randomUUID();
    private final UUID matchId = UUID.randomUUID();
    private final UUID inviterPlayerId = UUID.randomUUID();

    @Test
    void shouldCreateGuestAndTrimName() {
        var guest = new Guest(id, matchId, inviterPlayerId, "  Alex  ");

        assertThat(guest.id()).isEqualTo(id);
        assertThat(guest.matchId()).isEqualTo(matchId);
        assertThat(guest.inviterPlayerId()).isEqualTo(inviterPlayerId);
        assertThat(guest.name()).isEqualTo("Alex");
    }

    @Test
    void shouldRejectNullIds() {
        assertThatThrownBy(() -> new Guest(null, matchId, inviterPlayerId, "Alex"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Guest(id, null, inviterPlayerId, "Alex"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Guest(id, matchId, null, "Alex"))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectNullName() {
        assertThatThrownBy(() -> new Guest(id, matchId, inviterPlayerId, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectBlankName() {
        assertThatThrownBy(() -> new Guest(id, matchId, inviterPlayerId, ""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Guest(id, matchId, inviterPlayerId, "   "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectTooLongName() {
        assertThatThrownBy(() -> new Guest(id, matchId, inviterPlayerId, "a".repeat(256)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
