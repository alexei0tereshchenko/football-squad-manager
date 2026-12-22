package com.footballsquad.player;

import java.util.UUID;

public record PlayerCreatedEvent(
        UUID playerId,
        String firstName,
        String lastName,
        String telegramUsername
) {
}
