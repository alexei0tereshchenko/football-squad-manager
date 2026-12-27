package com.footballsquad.attendance;

import com.footballsquad.match.MatchStatus;

import java.util.UUID;

public class AttendanceNotWritableException extends RuntimeException {

    public AttendanceNotWritableException(UUID matchId, MatchStatus status) {
        super("Attendance is not writable for match " + matchId + " with status " + status);
    }
}
