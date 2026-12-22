package com.footballsquad.player;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

public record Player(
        UUID id,
        String firstName,
        String lastName,
        String telegramUsername
) {
    private static final Pattern TELEGRAM_USERNAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{4,31}$");

    public Player {
        Objects.requireNonNull(id, "id must not be null");

        if (firstName == null || firstName.isBlank()) {
            throw new IllegalArgumentException("firstName must not be blank");
        }
        firstName = firstName.trim();

        if (lastName == null || lastName.isBlank()) {
            throw new IllegalArgumentException("lastName must not be blank");
        }
        lastName = lastName.trim();

        if (telegramUsername != null) {
            telegramUsername = telegramUsername.trim();
            if (telegramUsername.isBlank()) {
                telegramUsername = null;
            } else {
                if (telegramUsername.startsWith("@")) {
                    telegramUsername = telegramUsername.substring(1);
                }
                telegramUsername = telegramUsername.toLowerCase(Locale.ROOT);
                if (!TELEGRAM_USERNAME_PATTERN.matcher(telegramUsername).matches()) {
                    throw new IllegalArgumentException("Invalid telegram username");
                }
            }
        }
    }
}
