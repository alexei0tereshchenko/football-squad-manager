package com.footballsquad.attendance.internal;

import com.footballsquad.attendance.Attendance;
import com.footballsquad.attendance.AttendanceStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "attendances")
public class AttendanceEntity {

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private AttendanceStatus status;

    protected AttendanceEntity() {
    }

    private AttendanceEntity(UUID id, UUID matchId, UUID playerId, AttendanceStatus status) {
        this.id = id;
        this.matchId = matchId;
        this.playerId = playerId;
        this.status = status;
    }

    public static AttendanceEntity from(Attendance attendance) {
        Objects.requireNonNull(attendance, "attendance must not be null");
        return new AttendanceEntity(
                attendance.id(),
                attendance.matchId(),
                attendance.playerId(),
                attendance.status()
        );
    }

    public Attendance toDomain() {
        return new Attendance(id, matchId, playerId, status);
    }

    public void setStatus(AttendanceStatus status) {
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    public UUID getId() {
        return id;
    }

    public UUID getMatchId() {
        return matchId;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public AttendanceStatus getStatus() {
        return status;
    }
}
