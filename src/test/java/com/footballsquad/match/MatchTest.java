package com.footballsquad.match;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class MatchTest {

    private final LocalDateTime future = LocalDateTime.now().plusDays(1);

    @Test
    void shouldCreateScheduledMatch() {
        var id = UUID.randomUUID();
        var match = new Match(id, future, "Pitch 1", 10, MatchStatus.SCHEDULED, null);

        assertThat(match.id()).isEqualTo(id);
        assertThat(match.scheduledAt()).isEqualTo(future);
        assertThat(match.location()).isEqualTo("Pitch 1");
        assertThat(match.maxPlayers()).isEqualTo(10);
        assertThat(match.status()).isEqualTo(MatchStatus.SCHEDULED);
        assertThat(match.cancellationReason()).isNull();
    }

    @Test
    void shouldNormalizeLocationAndReason() {
        var match = new Match(UUID.randomUUID(), future, "  Pitch 1  ", 10, MatchStatus.SCHEDULED, null);
        assertThat(match.location()).isEqualTo("Pitch 1");

        var cancelled = match.cancel("  not enough players  ");
        assertThat(cancelled.status()).isEqualTo(MatchStatus.CANCELLED);
        assertThat(cancelled.cancellationReason()).isEqualTo("not enough players");
        assertThat(cancelled.location()).isEqualTo("Pitch 1");
    }

    @Test
    void shouldConvertBlankLocationToNull() {
        var match = new Match(UUID.randomUUID(), future, "   ", null, MatchStatus.SCHEDULED, null);
        assertThat(match.location()).isNull();
    }

    @Test
    void shouldRejectNullId() {
        assertThatThrownBy(() -> new Match(null, future, null, null, MatchStatus.SCHEDULED, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectNullScheduledAt() {
        assertThatThrownBy(() -> new Match(UUID.randomUUID(), null, null, null, MatchStatus.SCHEDULED, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectNonPositiveMaxPlayers() {
        assertThatThrownBy(() -> new Match(UUID.randomUUID(), future, null, 0, MatchStatus.SCHEDULED, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Match(UUID.randomUUID(), future, null, -1, MatchStatus.SCHEDULED, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldAllowNullMaxPlayers() {
        var match = new Match(UUID.randomUUID(), future, null, null, MatchStatus.SCHEDULED, null);
        assertThat(match.maxPlayers()).isNull();
    }

    @Test
    void shouldRejectTooLongLocation() {
        var longLocation = "a".repeat(256);
        assertThatThrownBy(() -> new Match(UUID.randomUUID(), future, longLocation, null, MatchStatus.SCHEDULED, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNullCancellationReason() {
        var match = new Match(UUID.randomUUID(), future, null, null, MatchStatus.SCHEDULED, null);
        assertThatThrownBy(() -> match.cancel(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
    }

    @Test
    void shouldRejectBlankCancellationReason() {
        var match = new Match(UUID.randomUUID(), future, null, null, MatchStatus.SCHEDULED, null);
        assertThatThrownBy(() -> match.cancel("   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
    }

    @Test
    void shouldRejectCancelledMatchWithoutReason() {
        assertThatThrownBy(() -> new Match(UUID.randomUUID(), future, null, null, MatchStatus.CANCELLED, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Match(UUID.randomUUID(), future, null, null, MatchStatus.CANCELLED, "   "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectCancelWhenAlreadyCancelled() {
        var match = new Match(UUID.randomUUID(), future, null, null, MatchStatus.CANCELLED, "reason");
        assertThatThrownBy(() -> match.cancel("again"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectCancellationReasonOnScheduledMatch() {
        assertThatThrownBy(() -> new Match(UUID.randomUUID(), future, null, null, MatchStatus.SCHEDULED, "reason"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}