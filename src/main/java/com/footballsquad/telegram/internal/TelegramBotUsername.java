package com.footballsquad.telegram.internal;

import java.util.Locale;

final class TelegramBotUsername {

    private TelegramBotUsername() {
    }

    static String normalize(String username) {
        if (username == null) {
            return "";
        }
        var normalized = username.trim();
        if (normalized.startsWith("@")) {
            normalized = normalized.substring(1);
        }
        return normalized.toLowerCase(Locale.ROOT);
    }
}
