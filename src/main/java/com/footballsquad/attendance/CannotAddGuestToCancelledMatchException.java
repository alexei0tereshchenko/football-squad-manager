package com.footballsquad.attendance;

import java.util.UUID;

public class CannotAddGuestToCancelledMatchException extends RuntimeException {

    public CannotAddGuestToCancelledMatchException(UUID matchId) {
        super("Cannot add guest to cancelled match: " + matchId);
    }
}
