package com.footballsquad.match.internal;

import com.footballsquad.match.Match;
import com.footballsquad.match.MatchStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "matches")
public class MatchEntity {

    @Id
    private UUID id;

    @Column(name = "scheduled_at", nullable = false)
    private LocalDateTime scheduledAt;

    private String location;

    @Column(name = "max_players")
    private Integer maxPlayers;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MatchStatus status;

    @Column(name = "cancellation_reason")
    private String cancellationReason;

    protected MatchEntity() {
    }

    private MatchEntity(
            UUID id,
            LocalDateTime scheduledAt,
            String location,
            Integer maxPlayers,
            MatchStatus status,
            String cancellationReason
    ) {
        this.id = id;
        this.scheduledAt = scheduledAt;
        this.location = location;
        this.maxPlayers = maxPlayers;
        this.status = status;
        this.cancellationReason = cancellationReason;
    }

    public static MatchEntity from(Match match) {
        return new MatchEntity(
                match.id(),
                match.scheduledAt(),
                match.location(),
                match.maxPlayers(),
                match.status(),
                match.cancellationReason()
        );
    }

    public Match toDomain() {
        return new Match(id, scheduledAt, location, maxPlayers, status, cancellationReason);
    }

    public UUID getId() {
        return id;
    }

    public LocalDateTime getScheduledAt() {
        return scheduledAt;
    }

    public String getLocation() {
        return location;
    }

    public Integer getMaxPlayers() {
        return maxPlayers;
    }

    public MatchStatus getStatus() {
        return status;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }
}
