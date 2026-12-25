package com.footballsquad.squad.internal;

import com.footballsquad.squad.Squad;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "squads")
public class SquadEntity {

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "squad_team_a_players", joinColumns = @JoinColumn(name = "squad_id"))
    @OrderColumn(name = "position")
    @Column(name = "player_id")
    private List<UUID> teamA = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "squad_team_b_players", joinColumns = @JoinColumn(name = "squad_id"))
    @OrderColumn(name = "position")
    @Column(name = "player_id")
    private List<UUID> teamB = new ArrayList<>();

    protected SquadEntity() {
    }

    private SquadEntity(
            UUID id,
            UUID matchId,
            List<UUID> teamA,
            List<UUID> teamB
    ) {
        this.id = id;
        this.matchId = matchId;
        this.teamA = new ArrayList<>(teamA);
        this.teamB = new ArrayList<>(teamB);
    }

    public static SquadEntity from(Squad squad) {
        Objects.requireNonNull(squad, "squad must not be null");
        return new SquadEntity(
                squad.id(),
                squad.matchId(),
                squad.teamA(),
                squad.teamB()
        );
    }

    public Squad toDomain() {
        return new Squad(id, matchId, teamA, teamB);
    }

    public UUID getId() {
        return id;
    }

    public UUID getMatchId() {
        return matchId;
    }

    public List<UUID> getTeamA() {
        return teamA;
    }

    public List<UUID> getTeamB() {
        return teamB;
    }
}
