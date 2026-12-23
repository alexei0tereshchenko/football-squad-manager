package com.footballsquad.rating;

import java.util.UUID;

public class CannotRateCancelledMatchException extends RuntimeException {

    public CannotRateCancelledMatchException(UUID matchId) {
        super("Cannot rate cancelled match: " + matchId);
    }
}
