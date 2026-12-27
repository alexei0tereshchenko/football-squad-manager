package com.footballsquad.attendance;

import java.util.UUID;

public class CannotRemoveGuestFromCancelledMatchException extends RuntimeException {

    public CannotRemoveGuestFromCancelledMatchException(UUID matchId) {
        super("Cannot remove guest from cancelled match: " + matchId);
    }
}
