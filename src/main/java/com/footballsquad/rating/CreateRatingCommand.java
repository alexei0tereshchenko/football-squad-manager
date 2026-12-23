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
    }
}
