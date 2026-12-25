package com.footballsquad.squad;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class TeamBalancer {

    private TeamBalancer() {
    }

    public static BalanceResult balance(List<UUID> playerIds, Map<UUID, Double> ratings) {
        Objects.requireNonNull(playerIds, "playerIds must not be null");
        Objects.requireNonNull(ratings, "ratings must not be null");
        if (playerIds.size() < 2) {
            throw new IllegalArgumentException("at least two players are required");
        }
        if (playerIds.stream().anyMatch(Objects::isNull)) {
            throw new NullPointerException("playerIds must not contain null");
        }
        if (new HashSet<>(playerIds).size() != playerIds.size()) {
            throw new IllegalArgumentException("playerIds must not contain duplicates");
        }
        for (var playerId : playerIds) {
            if (ratings.get(playerId) == null) {
                throw new IllegalArgumentException("missing rating for player " + playerId);
            }
        }

        var sortedPlayerIds = playerIds.stream()
                .sorted(Comparator
                        .comparing((UUID playerId) -> ratings.get(playerId))
                        .reversed()
                        .thenComparing(UUID::toString))
                .toList();

        var maxTeamSize = (playerIds.size() + 1) / 2;
        var teamA = new java.util.ArrayList<UUID>(maxTeamSize);
        var teamB = new java.util.ArrayList<UUID>(maxTeamSize);
        var sumA = 0.0;
        var sumB = 0.0;

        for (var playerId : sortedPlayerIds) {
            var rating = ratings.get(playerId);
            if (teamA.size() >= maxTeamSize) {
                teamB.add(playerId);
                sumB += rating;
            } else if (teamB.size() >= maxTeamSize) {
                teamA.add(playerId);
                sumA += rating;
            } else if (Double.compare(sumA, sumB) < 0) {
                teamA.add(playerId);
                sumA += rating;
            } else if (Double.compare(sumA, sumB) > 0) {
                teamB.add(playerId);
                sumB += rating;
            } else if (teamA.size() < teamB.size()) {
                teamA.add(playerId);
                sumA += rating;
            } else if (teamB.size() < teamA.size()) {
                teamB.add(playerId);
                sumB += rating;
            } else {
                teamA.add(playerId);
                sumA += rating;
            }
        }

        return new BalanceResult(teamA, teamB);
    }

    public record BalanceResult(List<UUID> teamA, List<UUID> teamB) {
        public BalanceResult {
            Objects.requireNonNull(teamA, "teamA must not be null");
            Objects.requireNonNull(teamB, "teamB must not be null");
            teamA = List.copyOf(teamA);
            teamB = List.copyOf(teamB);
        }
    }
}
