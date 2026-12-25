package com.footballsquad.telegram.internal;

import java.util.Locale;
import java.util.Optional;

final class TelegramCommandParser {

    private TelegramCommandParser() {
    }

    record ParsedCommand(String name, String args) {
    }

    static String normalizeBotUsername(String raw) {
        if (raw == null) {
            return "";
        }
        var normalized = raw.trim();
        if (normalized.startsWith("@")) {
            normalized = normalized.substring(1);
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    static Optional<ParsedCommand> parse(String text, String normalizedBotUsername) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }

        var trimmed = text.trim();
        var separator = firstWhitespace(trimmed);
        var token = separator < 0 ? trimmed : trimmed.substring(0, separator);
        var args = separator < 0 ? "" : trimmed.substring(separator).trim();
        if (!token.startsWith("/")) {
            return Optional.empty();
        }

        var name = token;
        var botSuffixIndex = token.indexOf('@');
        if (botSuffixIndex >= 0) {
            var suffix = token.substring(botSuffixIndex + 1);
            var expectedBotUsername = normalizeBotUsername(normalizedBotUsername);
            if (suffix.isEmpty() || expectedBotUsername.isEmpty()
                    || !suffix.equalsIgnoreCase(expectedBotUsername)) {
                return Optional.empty();
            }
            name = token.substring(0, botSuffixIndex);
        }
        return Optional.of(new ParsedCommand(name, args));
    }

    private static int firstWhitespace(String value) {
        for (var index = 0; index < value.length(); index++) {
            if (Character.isWhitespace(value.charAt(index))) {
                return index;
            }
        }
        return -1;
    }
}
