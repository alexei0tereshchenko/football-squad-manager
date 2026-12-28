package com.footballsquad.telegram.internal;

import java.util.UUID;

public class PlayerAlreadyBoundException extends RuntimeException {

    private final UUID playerId;
    private final long telegramUserId;

    public PlayerAlreadyBoundException(UUID playerId, long telegramUserId) {
        this(playerId, telegramUserId, null);
    }

    public PlayerAlreadyBoundException(UUID playerId, long telegramUserId, Throwable cause) {
        super("Player " + playerId + " is already bound to another Telegram user", cause);
        this.playerId = playerId;
        this.telegramUserId = telegramUserId;
    }

    public UUID playerId() {
        return playerId;
    }

    public long telegramUserId() {
        return telegramUserId;
    }
}
