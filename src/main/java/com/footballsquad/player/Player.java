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
    private static final int MAX_NAME_LENGTH = 255;
    private static final Pattern TELEGRAM_USERNAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{4,31}$");

    public Player {
        Objects.requireNonNull(id, "id must not be null");

        firstName = normalizeName(firstName, "firstName");
        lastName = normalizeName(lastName, "lastName");

        if (telegramUsername != null) {
            telegramUsername = telegramUsername.trim();
            if (telegramUsername.startsWith("@")) {
                telegramUsername = telegramUsername.substring(1);
            }
            telegramUsername = telegramUsername.toLowerCase(Locale.ROOT);
            if (telegramUsername.isBlank()) {
                telegramUsername = null;
            } else if (!TELEGRAM_USERNAME_PATTERN.matcher(telegramUsername).matches()) {
                throw new IllegalArgumentException("Invalid telegram username");
            }
        }
    }

    private static String normalizeName(String value, String fieldName) {
        if (value == null) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        var normalized = value.trim();
        if (normalized.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        if (normalized.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(fieldName + " must not exceed " + MAX_NAME_LENGTH + " characters");
        }
        return normalized;
    }
}
