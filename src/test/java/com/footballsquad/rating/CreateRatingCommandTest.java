package com.footballsquad.rating;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CreateRatingCommandTest {

    private final UUID matchId = UUID.randomUUID();
    private final UUID playerId = UUID.randomUUID();
    private final UUID raterId = UUID.randomUUID();

    @Test
    void shouldAcceptValidOutfieldCommand() {
        var command = new CreateRatingCommand(matchId, playerId, raterId, 8, 7, 6, null, "  solid  ");

        assertThat(command.matchId()).isEqualTo(matchId);
        assertThat(command.playerId()).isEqualTo(playerId);
        assertThat(command.raterId()).isEqualTo(raterId);
        assertThat(command.finishing()).isEqualTo(8);
        assertThat(command.attackProgression()).isEqualTo(7);
        assertThat(command.defending()).isEqualTo(6);
        assertThat(command.goalkeeping()).isNull();
        assertThat(command.comment()).isEqualTo("solid");
    }

    @Test
    void shouldAcceptValidGoalkeepingCommand() {
        var command = new CreateRatingCommand(matchId, playerId, raterId, null, null, null, 9, null);

        assertThat(command.finishing()).isNull();
        assertThat(command.attackProgression()).isNull();
        assertThat(command.defending()).isNull();
        assertThat(command.goalkeeping()).isEqualTo(9);
    }

    @Test
    void shouldRejectMixedOutfieldAndGoalkeeping() {
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 8, 7, 6, 5, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectIncompleteOutfield() {
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 8, null, 6, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNoScoresAtAll() {
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNullIds() {
        assertThatThrownBy(() -> new CreateRatingCommand(
                null, playerId, raterId, 8, 7, 6, null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, null, raterId, 8, 7, 6, null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, null, 8, 7, 6, null, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldAcceptBoundaryScores() {
        assertThatCode(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 1, 1, 1, null, null))
                .doesNotThrowAnyException();
        assertThatCode(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 10, 10, 10, null, null))
                .doesNotThrowAnyException();
        assertThatCode(() -> new CreateRatingCommand(
                matchId, playerId, raterId, null, null, null, 1, null))
                .doesNotThrowAnyException();
        assertThatCode(() -> new CreateRatingCommand(
                matchId, playerId, raterId, null, null, null, 10, null))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldRejectOutOfRangeScoresForEachParameter() {
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 0, 7, 6, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 11, 7, 6, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 8, 0, 6, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 8, 11, 6, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 8, 7, 0, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 8, 7, 11, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, null, null, null, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, null, null, null, 11, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldAcceptCommentOfMaxLengthAndRejectLonger() {
        var maxLengthComment = "a".repeat(500);

        var accepted = new CreateRatingCommand(
                matchId, playerId, raterId, 8, 7, 6, null, maxLengthComment);
        assertThat(accepted.comment()).hasSize(500);

        var tooLongComment = "a".repeat(501);
        assertThatThrownBy(() -> new CreateRatingCommand(
                matchId, playerId, raterId, 8, 7, 6, null, tooLongComment))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldNormalizeBlankCommentToNull() {
        var blank = new CreateRatingCommand(
                matchId, playerId, raterId, 8, 7, 6, null, "   ");
        assertThat(blank.comment()).isNull();

        var padded = new CreateRatingCommand(
                matchId, playerId, raterId, 8, 7, 6, null, "  good game  ");
        assertThat(padded.comment()).isEqualTo("good game");
    }
}
