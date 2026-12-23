package com.footballsquad.rating.internal;

import com.footballsquad.rating.Rating;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "ratings")
public class RatingEntity {

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "rater_id", nullable = false)
    private UUID raterId;

    private Integer finishing;

    @Column(name = "attack_progression")
    private Integer attackProgression;

    private Integer defending;

    private Integer goalkeeping;

    private String comment;

    protected RatingEntity() {
    }

    private RatingEntity(
            UUID id,
            UUID matchId,
            UUID playerId,
            UUID raterId,
            Integer finishing,
            Integer attackProgression,
            Integer defending,
            Integer goalkeeping,
            String comment
    ) {
        this.id = id;
        this.matchId = matchId;
        this.playerId = playerId;
        this.raterId = raterId;
        this.finishing = finishing;
        this.attackProgression = attackProgression;
        this.defending = defending;
        this.goalkeeping = goalkeeping;
        this.comment = comment;
    }

    public static RatingEntity from(Rating rating) {
        Objects.requireNonNull(rating, "rating must not be null");
        return new RatingEntity(
                rating.id(),
                rating.matchId(),
                rating.playerId(),
                rating.raterId(),
                rating.finishing(),
                rating.attackProgression(),
                rating.defending(),
                rating.goalkeeping(),
                rating.comment()
        );
    }

    public void applyFrom(Rating rating) {
        Objects.requireNonNull(rating, "rating must not be null");
        if (!Objects.equals(id, rating.id())) {
            throw new IllegalArgumentException(
                    "Cannot apply rating " + rating.id() + " to entity with id " + id);
        }
        this.matchId = rating.matchId();
        this.playerId = rating.playerId();
        this.raterId = rating.raterId();
        this.finishing = rating.finishing();
        this.attackProgression = rating.attackProgression();
        this.defending = rating.defending();
        this.goalkeeping = rating.goalkeeping();
        this.comment = rating.comment();
    }

    public Rating toDomain() {
        return new Rating(
                id,
                matchId,
                playerId,
                raterId,
                finishing,
                attackProgression,
                defending,
                goalkeeping,
                comment
        );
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

    public UUID getRaterId() {
        return raterId;
    }

    public Integer getFinishing() {
        return finishing;
    }

    public Integer getAttackProgression() {
        return attackProgression;
    }

    public Integer getDefending() {
        return defending;
    }

    public Integer getGoalkeeping() {
        return goalkeeping;
    }

    public String getComment() {
        return comment;
    }
}
