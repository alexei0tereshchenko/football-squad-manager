package com.footballsquad.attendance;

import java.util.UUID;

public record AttendanceChangedEvent(
        UUID attendanceId,
        UUID matchId,
        UUID playerId,
        AttendanceStatus status
) {
}
