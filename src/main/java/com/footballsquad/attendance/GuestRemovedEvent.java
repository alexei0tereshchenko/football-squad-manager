package com.footballsquad.attendance;

import java.util.UUID;

public record GuestRemovedEvent(
        UUID guestId,
        UUID matchId
) {
}
