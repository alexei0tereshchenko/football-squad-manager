package com.footballsquad.match;

import java.util.UUID;

public record MatchCancelledEvent(
        UUID matchId,
        String reason
) {
}
