package com.footballsquad.rating;

import java.util.UUID;

public record RatingSubmittedEvent(
        UUID ratingId,
        UUID matchId,
        UUID playerId,
        UUID raterId,
        Integer finishing,
        Integer attackProgression,
        Integer defending,
        Integer goalkeeping
) {
}
