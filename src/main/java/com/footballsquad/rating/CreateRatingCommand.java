package com.footballsquad.rating;

import java.util.Objects;
import java.util.UUID;

public record CreateRatingCommand(
        UUID matchId,
        UUID playerId,
        UUID raterId,
        Integer finishing,
        Integer attackProgression,
        Integer defending,
        Integer goalkeeping,
        String comment
) {
    public CreateRatingCommand {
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

    private static void validateScore(Integer value, String fieldName) {
        if (value != null && (value < 1 || value > 10)) {
            throw new IllegalArgumentException(fieldName + " must be between 1 and 10");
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
        if (normalized.length() > 500) {
            throw new IllegalArgumentException("comment must not exceed 500 characters");
        }
        return normalized;
    }
}
