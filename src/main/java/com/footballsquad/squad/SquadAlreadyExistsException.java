package com.footballsquad.squad;

import java.util.UUID;

public class SquadAlreadyExistsException extends RuntimeException {

    public SquadAlreadyExistsException(UUID matchId) {
        super("Squad already exists for match: " + matchId);
    }
}
