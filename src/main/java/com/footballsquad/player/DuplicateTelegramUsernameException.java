package com.footballsquad.player;

public class DuplicateTelegramUsernameException extends RuntimeException {

    public DuplicateTelegramUsernameException(String telegramUsername) {
        super("Player with telegram username already exists: " + telegramUsername);
    }

    public DuplicateTelegramUsernameException(String telegramUsername, Throwable cause) {
        super("Player with telegram username already exists: " + telegramUsername, cause);
    }
}
