package com.footballsquad.attendance;

import java.util.UUID;

/** Emitted on every successful vote upsert, including idempotent same-status votes; consumers should treat it as an update notification. */
public record AttendanceChangedEvent(
        UUID attendanceId,
        UUID matchId,
        UUID playerId,
        AttendanceStatus status
) {
}
