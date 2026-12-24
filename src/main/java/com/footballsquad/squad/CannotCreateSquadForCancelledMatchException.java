package com.footballsquad.squad;

import java.util.UUID;

public class CannotCreateSquadForCancelledMatchException extends RuntimeException {

    public CannotCreateSquadForCancelledMatchException(UUID matchId) {
        super("Cannot create squad for cancelled match: " + matchId);
    }
}
