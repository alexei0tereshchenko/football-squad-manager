package com.footballsquad.attendance;

import java.util.UUID;

public class DuplicateGuestException extends RuntimeException {

    public DuplicateGuestException(UUID matchId, UUID inviterPlayerId, String name) {
        super("Guest '" + name + "' already added by inviter " + inviterPlayerId + " for match " + matchId);
    }
}
