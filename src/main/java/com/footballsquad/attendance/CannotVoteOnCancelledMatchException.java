package com.footballsquad.attendance;

import java.util.UUID;

public class CannotVoteOnCancelledMatchException extends RuntimeException {

    public CannotVoteOnCancelledMatchException(UUID matchId) {
        super("Cannot vote on cancelled match: " + matchId);
    }
}
