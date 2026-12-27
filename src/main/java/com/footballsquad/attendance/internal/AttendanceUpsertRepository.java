package com.footballsquad.attendance.internal;

import com.footballsquad.attendance.Attendance;
import com.footballsquad.attendance.AttendanceStatus;

import java.util.UUID;

public interface AttendanceUpsertRepository {

    Attendance upsert(UUID matchId, UUID playerId, AttendanceStatus status);
}
