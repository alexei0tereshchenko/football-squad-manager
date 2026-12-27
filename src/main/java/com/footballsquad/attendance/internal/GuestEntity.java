package com.footballsquad.attendance.internal;

import com.footballsquad.attendance.Guest;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "guests")
public class GuestEntity {

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "inviter_player_id", nullable = false)
    private UUID inviterPlayerId;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    protected GuestEntity() {
    }

    private GuestEntity(UUID id, UUID matchId, UUID inviterPlayerId, String name) {
        this.id = id;
        this.matchId = matchId;
        this.inviterPlayerId = inviterPlayerId;
        this.name = name;
    }

    public static GuestEntity from(Guest guest) {
        Objects.requireNonNull(guest, "guest must not be null");
        return new GuestEntity(
                guest.id(),
                guest.matchId(),
                guest.inviterPlayerId(),
                guest.name()
        );
    }

    public Guest toDomain() {
        return new Guest(id, matchId, inviterPlayerId, name);
    }

    public UUID getId() {
        return id;
    }

    public UUID getMatchId() {
        return matchId;
    }

    public UUID getInviterPlayerId() {
        return inviterPlayerId;
    }

    public String getName() {
        return name;
    }
}
