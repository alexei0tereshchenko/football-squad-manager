package com.footballsquad.attendance.internal;

import com.footballsquad.attendance.Attendance;

public interface AttendanceUpsertRepository {

    Attendance upsert(Attendance attendance);
}
