package com.footballsquad.player;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

public record Player(
        UUID id,
        String firstName,
        String lastName,
        String telegramUsername
) {
    private static final Pattern TELEGRAM_USERNAME_PATTERN = Pattern.compile("^[a-z0-9_]{5,32}$");

    public Player {
        if (firstName == null || firstName.isBlank()) {
            throw new IllegalArgumentException("firstName must not be blank");
        }
        if (lastName == null || lastName.isBlank()) {
            throw new IllegalArgumentException("lastName must not be blank");
        }
        if (telegramUsername != null) {
            telegramUsername = telegramUsername.replaceFirst("^@", "").toLowerCase(Locale.ROOT);
            if (!TELEGRAM_USERNAME_PATTERN.matcher(telegramUsername).matches()) {
                throw new IllegalArgumentException("Invalid telegram username");
            }
        }
    }
}
