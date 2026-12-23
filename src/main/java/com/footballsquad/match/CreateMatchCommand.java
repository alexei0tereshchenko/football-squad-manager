package com.footballsquad.match;

import java.time.LocalDateTime;

public record CreateMatchCommand(
        LocalDateTime scheduledAt,
        String location,
        Integer maxPlayers
) {
}
