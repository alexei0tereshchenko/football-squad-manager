package com.footballsquad.squad;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SquadCreatedEventTest {

    private final UUID squadId = UUID.randomUUID();
    private final UUID matchId = UUID.randomUUID();

    @Test
    void shouldAcceptValidEvent() {
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var event = new SquadCreatedEvent(squadId, matchId, List.of(a), List.of(b));

        assertThat(event.squadId()).isEqualTo(squadId);
        assertThat(event.matchId()).isEqualTo(matchId);
        assertThat(event.teamA()).containsExactly(a);
        assertThat(event.teamB()).containsExactly(b);
    }

    @Test
    void shouldRejectNullIds() {
        assertThatThrownBy(() -> new SquadCreatedEvent(
                null, matchId, List.of(UUID.randomUUID()), List.of(UUID.randomUUID())))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new SquadCreatedEvent(
                squadId, null, List.of(UUID.randomUUID()), List.of(UUID.randomUUID())))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectNullTeams() {
        assertThatThrownBy(() -> new SquadCreatedEvent(
                squadId, matchId, null, List.of(UUID.randomUUID())))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new SquadCreatedEvent(
                squadId, matchId, List.of(UUID.randomUUID()), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldDefensivelyCopyTeams() {
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var teamA = new ArrayList<>(List.of(a));
        var teamB = new ArrayList<>(List.of(b));
        var event = new SquadCreatedEvent(squadId, matchId, teamA, teamB);

        teamA.add(UUID.randomUUID());
        teamB.add(UUID.randomUUID());

        assertThat(event.teamA()).containsExactly(a);
        assertThat(event.teamB()).containsExactly(b);
    }

    @Test
    void shouldExposeImmutableTeams() {
        var event = new SquadCreatedEvent(
                squadId,
                matchId,
                new ArrayList<>(List.of(UUID.randomUUID())),
                new ArrayList<>(List.of(UUID.randomUUID()))
        );

        assertThatThrownBy(() -> event.teamA().add(UUID.randomUUID()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.teamB().add(UUID.randomUUID()))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldRejectNullTeamElements() {
        assertThatThrownBy(() -> new SquadCreatedEvent(
                squadId, matchId, Arrays.asList((UUID) null), List.of(UUID.randomUUID())))
                .isInstanceOf(NullPointerException.class);
    }
}
