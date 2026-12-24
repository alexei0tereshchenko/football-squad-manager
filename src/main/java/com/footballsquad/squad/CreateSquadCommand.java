package com.footballsquad.squad;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record CreateSquadCommand(
        UUID matchId,
        List<UUID> playerIds
) {
    public CreateSquadCommand {
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(playerIds, "playerIds must not be null");

        if (playerIds.size() < 2) {
            throw new IllegalArgumentException("playerIds must contain at least two players");
        }
        if (playerIds.stream().anyMatch(Objects::isNull)) {
            throw new NullPointerException("playerIds must not contain null");
        }
        if (new HashSet<>(playerIds).size() != playerIds.size()) {
            throw new IllegalArgumentException("playerIds must not contain duplicates");
        }

        playerIds = List.copyOf(playerIds);
    }
}
