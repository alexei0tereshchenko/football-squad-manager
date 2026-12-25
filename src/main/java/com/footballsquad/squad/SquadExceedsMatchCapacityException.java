package com.footballsquad.squad;

import java.util.UUID;

public class SquadExceedsMatchCapacityException extends RuntimeException {

    public SquadExceedsMatchCapacityException(UUID matchId, int maxPlayers, int playerCount) {
        super("Squad size " + playerCount + " exceeds match capacity " + maxPlayers
                + " for match: " + matchId);
    }
}
