package com.footballsquad.attendance;

import java.util.Objects;
import java.util.UUID;

public record Attendance(
        UUID id,
        UUID matchId,
        UUID playerId,
        AttendanceStatus status
) {
    public Attendance {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(playerId, "playerId must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }
}
