package com.footballsquad.squad;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record SquadCreatedEvent(
        UUID squadId,
        UUID matchId,
        List<UUID> teamA,
        List<UUID> teamB
) {
    public SquadCreatedEvent {
        Objects.requireNonNull(squadId, "squadId must not be null");
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(teamA, "teamA must not be null");
        Objects.requireNonNull(teamB, "teamB must not be null");
        teamA = List.copyOf(teamA);
        teamB = List.copyOf(teamB);
    }
}
