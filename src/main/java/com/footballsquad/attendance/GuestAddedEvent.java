package com.footballsquad.attendance;

import java.util.UUID;

public record GuestAddedEvent(
        UUID guestId,
        UUID matchId,
        UUID inviterPlayerId,
        String name
) {
}
