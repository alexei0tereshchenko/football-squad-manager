package com.footballsquad.squad;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class SquadTest {

    @Test
    void shouldCreateValidSquad() {
        var id = UUID.randomUUID();
        var matchId = UUID.randomUUID();
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var c = UUID.randomUUID();
        var d = UUID.randomUUID();

        var squad = new Squad(id, matchId, List.of(a, b), List.of(c, d));

        assertThat(squad.id()).isEqualTo(id);
        assertThat(squad.matchId()).isEqualTo(matchId);
        assertThat(squad.teamA()).containsExactlyInAnyOrder(a, b);
        assertThat(squad.teamB()).containsExactlyInAnyOrder(c, d);
    }

    @Test
    void shouldRejectNullIds() {
        assertThatThrownBy(() -> new Squad(null, UUID.randomUUID(),
                List.of(UUID.randomUUID()), List.of(UUID.randomUUID())))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Squad(UUID.randomUUID(), null,
                List.of(UUID.randomUUID()), List.of(UUID.randomUUID())))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectNullOrEmptyTeams() {
        assertThatThrownBy(() -> new Squad(UUID.randomUUID(), UUID.randomUUID(),
                null, List.of(UUID.randomUUID())))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Squad(UUID.randomUUID(), UUID.randomUUID(),
                List.of(), List.of(UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNullPlayerId() {
        assertThatThrownBy(() -> new Squad(UUID.randomUUID(), UUID.randomUUID(),
                java.util.Arrays.asList((UUID) null), List.of(UUID.randomUUID())))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectOverlappingTeams() {
        var player = UUID.randomUUID();
        assertThatThrownBy(() -> new Squad(UUID.randomUUID(), UUID.randomUUID(),
                List.of(player), List.of(player)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectDuplicateWithinTeam() {
        var player = UUID.randomUUID();
        assertThatThrownBy(() -> new Squad(UUID.randomUUID(), UUID.randomUUID(),
                List.of(player, player), List.of(UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectSizeDifferenceGreaterThanOne() {
        assertThatThrownBy(() -> new Squad(UUID.randomUUID(), UUID.randomUUID(),
                List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()),
                List.of(UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class);
    }
}