package com.footballsquad.match;

import java.time.LocalDateTime;
import java.util.UUID;

public record MatchCreatedEvent(
        UUID matchId,
        LocalDateTime scheduledAt,
        String location
) {
}
