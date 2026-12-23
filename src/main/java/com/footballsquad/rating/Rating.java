package com.footballsquad.rating;

import java.util.Objects;
import java.util.UUID;

public record Rating(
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
    private static final int MIN_SCORE = 1;
    private static final int MAX_SCORE = 10;
    private static final int MAX_COMMENT_LENGTH = 500;

    public Rating {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(playerId, "playerId must not be null");
        Objects.requireNonNull(raterId, "raterId must not be null");

        var outfield = finishing != null
                && attackProgression != null
                && defending != null
                && goalkeeping == null;
        var goalkeepingOnly = finishing == null
                && attackProgression == null
                && defending == null
                && goalkeeping != null;
        if (!outfield && !goalkeepingOnly) {
            throw new IllegalArgumentException(
                    "rating must contain either all outfield parameters or only goalkeeping");
        }

        validateScore(finishing, "finishing");
        validateScore(attackProgression, "attackProgression");
        validateScore(defending, "defending");
        validateScore(goalkeeping, "goalkeeping");

        comment = normalizeComment(comment);
    }

    public boolean isOutfield() {
        return finishing != null;
    }

    public boolean isGoalkeeping() {
        return goalkeeping != null;
    }

    public static Rating outfield(
            UUID id,
            UUID matchId,
            UUID playerId,
            UUID raterId,
            Integer finishing,
            Integer attackProgression,
            Integer defending,
            String comment
    ) {
        return new Rating(id, matchId, playerId, raterId,
                finishing, attackProgression, defending, null, comment);
    }

    public static Rating goalkeeping(
            UUID id,
            UUID matchId,
            UUID playerId,
            UUID raterId,
            Integer goalkeeping,
            String comment
    ) {
        return new Rating(id, matchId, playerId, raterId,
                null, null, null, goalkeeping, comment);
    }

    private static void validateScore(Integer value, String fieldName) {
        if (value != null && (value < MIN_SCORE || value > MAX_SCORE)) {
            throw new IllegalArgumentException(fieldName + " must be between " + MIN_SCORE + " and " + MAX_SCORE);
        }
    }

    private static String normalizeComment(String comment) {
        if (comment == null) {
            return null;
        }
        var normalized = comment.trim();
        if (normalized.isBlank()) {
            return null;
        }
        if (normalized.length() > MAX_COMMENT_LENGTH) {
            throw new IllegalArgumentException(
                    "comment must not exceed " + MAX_COMMENT_LENGTH + " characters");
        }
        return normalized;
    }
}
