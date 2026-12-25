package com.footballsquad.squad;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TeamBalancerBalanceResultTest {

    @Test
    void shouldRejectNullTeams() {
        assertThatThrownBy(() -> new TeamBalancer.BalanceResult(
                null, List.of(UUID.randomUUID())))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new TeamBalancer.BalanceResult(
                List.of(UUID.randomUUID()), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldDefensivelyCopyTeams() {
        var p1 = UUID.randomUUID();
        var p2 = UUID.randomUUID();
        var teamA = new ArrayList<>(List.of(p1));
        var teamB = new ArrayList<>(List.of(p2));

        var result = new TeamBalancer.BalanceResult(teamA, teamB);
        teamA.add(UUID.randomUUID());
        teamB.add(UUID.randomUUID());

        assertThat(result.teamA()).containsExactly(p1);
        assertThat(result.teamB()).containsExactly(p2);
    }

    @Test
    void shouldExposeImmutableTeams() {
        var result = new TeamBalancer.BalanceResult(
                new ArrayList<>(List.of(UUID.randomUUID())),
                new ArrayList<>(List.of(UUID.randomUUID()))
        );

        assertThatThrownBy(() -> result.teamA().add(UUID.randomUUID()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> result.teamB().add(UUID.randomUUID()))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
