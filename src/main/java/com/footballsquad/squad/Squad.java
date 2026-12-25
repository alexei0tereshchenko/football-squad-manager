package com.footballsquad.squad;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record Squad(
        UUID id,
        UUID matchId,
        List<UUID> teamA,
        List<UUID> teamB
) {
    public Squad {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(teamA, "teamA must not be null");
        Objects.requireNonNull(teamB, "teamB must not be null");

        if (teamA.isEmpty() || teamB.isEmpty()) {
            throw new IllegalArgumentException("teams must not be empty");
        }
        if (teamA.stream().anyMatch(Objects::isNull) || teamB.stream().anyMatch(Objects::isNull)) {
            throw new NullPointerException("team player ids must not contain null");
        }
        var players = new HashSet<UUID>();
        players.addAll(teamA);
        if (players.size() != teamA.size()) {
            throw new IllegalArgumentException("team player ids must be unique");
        }
        players.addAll(teamB);
        if (players.size() != teamA.size() + teamB.size()) {
            throw new IllegalArgumentException("team player ids must be unique");
        }
        if (Math.abs(teamA.size() - teamB.size()) > 1) {
            throw new IllegalArgumentException("team sizes must differ by at most one");
        }

        teamA = List.copyOf(teamA);
        teamB = List.copyOf(teamB);
    }
}
