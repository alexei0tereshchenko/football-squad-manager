package com.footballsquad.attendance;

import java.util.Objects;
import java.util.UUID;

public record Guest(
        UUID id,
        UUID matchId,
        UUID inviterPlayerId,
        String name
) {
    private static final int MAX_NAME_LENGTH = 255;

    public Guest {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(inviterPlayerId, "inviterPlayerId must not be null");
        Objects.requireNonNull(name, "name must not be null");
        name = name.trim();
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "name must not exceed " + MAX_NAME_LENGTH + " characters");
        }
    }
}
