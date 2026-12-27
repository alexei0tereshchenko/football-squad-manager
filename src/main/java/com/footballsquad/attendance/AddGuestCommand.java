package com.footballsquad.attendance;

import java.util.Objects;
import java.util.UUID;

public record AddGuestCommand(
        UUID matchId,
        UUID inviterPlayerId,
        String name
) {
    public AddGuestCommand {
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(inviterPlayerId, "inviterPlayerId must not be null");
        Objects.requireNonNull(name, "name must not be null");
        name = name.trim();
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (name.length() > 255) {
            throw new IllegalArgumentException("name must not exceed 255 characters");
        }
    }
}
