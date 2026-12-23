package com.footballsquad.rating;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class RatingTest {

    private final UUID id = UUID.randomUUID();
    private final UUID matchId = UUID.randomUUID();
    private final UUID playerId = UUID.randomUUID();
    private final UUID raterId = UUID.randomUUID();

    @Test
    void shouldCreateOutfieldRating() {
        var rating = Rating.outfield(id, matchId, playerId, raterId, 8, 7, 6, "  good game  ");

        assertThat(rating.id()).isEqualTo(id);
        assertThat(rating.matchId()).isEqualTo(matchId);
        assertThat(rating.playerId()).isEqualTo(playerId);
        assertThat(rating.raterId()).isEqualTo(raterId);
        assertThat(rating.finishing()).isEqualTo(8);
        assertThat(rating.attackProgression()).isEqualTo(7);
        assertThat(rating.defending()).isEqualTo(6);
        assertThat(rating.goalkeeping()).isNull();
        assertThat(rating.comment()).isEqualTo("good game");
        assertThat(rating.isOutfield()).isTrue();
        assertThat(rating.isGoalkeeping()).isFalse();
    }

    @Test
    void shouldCreateGoalkeepingRating() {
        var rating = Rating.goalkeeping(id, matchId, playerId, raterId, 9, null);

        assertThat(rating.finishing()).isNull();
        assertThat(rating.attackProgression()).isNull();
        assertThat(rating.defending()).isNull();
        assertThat(rating.goalkeeping()).isEqualTo(9);
        assertThat(rating.comment()).isNull();
        assertThat(rating.isOutfield()).isFalse();
        assertThat(rating.isGoalkeeping()).isTrue();
    }

    @Test
    void shouldRejectMixedOutfieldAndGoalkeeping() {
        assertThatThrownBy(() -> new Rating(id, matchId, playerId, raterId,
                8, 7, 6, 9, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectIncompleteOutfield() {
        assertThatThrownBy(() -> new Rating(id, matchId, playerId, raterId,
                8, null, 6, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNoParamsAtAll() {
        assertThatThrownBy(() -> new Rating(id, matchId, playerId, raterId,
                null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNullIds() {
        assertThatThrownBy(() -> Rating.outfield(null, matchId, playerId, raterId, 8, 7, 6, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Rating.outfield(id, null, playerId, raterId, 8, 7, 6, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Rating.outfield(id, matchId, null, raterId, 8, 7, 6, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Rating.outfield(id, matchId, playerId, null, 8, 7, 6, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectOutOfRangeValues() {
        assertThatThrownBy(() -> Rating.outfield(id, matchId, playerId, raterId, 0, 7, 6, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Rating.outfield(id, matchId, playerId, raterId, 11, 7, 6, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Rating.outfield(id, matchId, playerId, raterId, 8, 0, 6, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Rating.outfield(id, matchId, playerId, raterId, 8, 7, 11, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Rating.goalkeeping(id, matchId, playerId, raterId, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Rating.goalkeeping(id, matchId, playerId, raterId, 11, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectTooLongComment() {
        var longComment = "a".repeat(501);
        assertThatThrownBy(() -> Rating.outfield(id, matchId, playerId, raterId, 8, 7, 6, longComment))
                .isInstanceOf(IllegalArgumentException.class);
    }
}