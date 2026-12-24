package com.footballsquad.squad;

import java.util.List;
import java.util.UUID;

public record SquadCreatedEvent(
        UUID squadId,
        UUID matchId,
        List<UUID> teamA,
        List<UUID> teamB
) {
}
