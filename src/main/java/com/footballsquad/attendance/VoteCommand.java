package com.footballsquad.attendance;

import java.util.Objects;
import java.util.UUID;

public record VoteCommand(
        UUID matchId,
        UUID playerId,
        AttendanceStatus status
) {
    public VoteCommand {
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(playerId, "playerId must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }
}
