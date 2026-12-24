package com.footballsquad.squad;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.*;

class TeamBalancerTest {

    private static double sum(List<UUID> team, Map<UUID, Double> ratings) {
        return team.stream().mapToDouble(ratings::get).sum();
    }

    @Test
    void shouldBalanceFourPlayersWithEqualTeamSums() {
        var p1 = UUID.randomUUID();
        var p2 = UUID.randomUUID();
        var p3 = UUID.randomUUID();
        var p4 = UUID.randomUUID();
        var ratings = Map.of(p1, 10.0, p2, 8.0, p3, 6.0, p4, 4.0);

        var result = TeamBalancer.balance(List.of(p1, p2, p3, p4), ratings);

        assertThat(result.teamA()).hasSize(2);
        assertThat(result.teamB()).hasSize(2);
        assertThat(Stream.concat(result.teamA().stream(), result.teamB().stream()).toList())
                .containsExactlyInAnyOrder(p1, p2, p3, p4);
        assertThat(result.teamA()).doesNotContainAnyElementsOf(result.teamB());
        assertThat(sum(result.teamA(), ratings)).isEqualTo(sum(result.teamB(), ratings));
    }

    @Test
    void shouldBalanceOddNumberOfPlayersWithMinimalDifference() {
        var p1 = UUID.randomUUID();
        var p2 = UUID.randomUUID();
        var p3 = UUID.randomUUID();
        var ratings = Map.of(p1, 10.0, p2, 9.0, p3, 1.0);

        var result = TeamBalancer.balance(List.of(p1, p2, p3), ratings);

        assertThat(Math.abs(result.teamA().size() - result.teamB().size())).isLessThanOrEqualTo(1);
        assertThat(Stream.concat(result.teamA().stream(), result.teamB().stream()).toList())
                .containsExactlyInAnyOrder(p1, p2, p3);
        assertThat(result.teamA()).doesNotContainAnyElementsOf(result.teamB());
        assertThat(sum(result.teamA(), ratings)).isEqualTo(sum(result.teamB(), ratings));
    }

    @Test
    void shouldRejectMissingRating() {
        var p1 = UUID.randomUUID();
        var p2 = UUID.randomUUID();

        assertThatThrownBy(() -> TeamBalancer.balance(List.of(p1, p2), Map.of(p1, 5.0)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNullArguments() {
        assertThatThrownBy(() -> TeamBalancer.balance(null, Map.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> TeamBalancer.balance(List.of(UUID.randomUUID()), null))
                .isInstanceOf(NullPointerException.class);
    }
}