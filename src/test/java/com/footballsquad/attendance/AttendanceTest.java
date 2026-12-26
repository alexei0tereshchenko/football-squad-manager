package com.footballsquad.attendance;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttendanceTest {

    private final UUID id = UUID.randomUUID();
    private final UUID matchId = UUID.randomUUID();
    private final UUID playerId = UUID.randomUUID();

    @Test
    void shouldCreateAttendance() {
        var attendance = new Attendance(id, matchId, playerId, AttendanceStatus.GOING);

        assertThat(attendance.id()).isEqualTo(id);
        assertThat(attendance.matchId()).isEqualTo(matchId);
        assertThat(attendance.playerId()).isEqualTo(playerId);
        assertThat(attendance.status()).isEqualTo(AttendanceStatus.GOING);
    }

    @Test
    void shouldRejectNullFields() {
        assertThatThrownBy(() -> new Attendance(null, matchId, playerId, AttendanceStatus.GOING))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Attendance(id, null, playerId, AttendanceStatus.GOING))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Attendance(id, matchId, null, AttendanceStatus.GOING))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Attendance(id, matchId, playerId, null))
                .isInstanceOf(NullPointerException.class);
    }
}
