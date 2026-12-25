package com.footballsquad.telegram.internal;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class TelegramAuthorization {

    private final Set<Long> allowedChatIds;
    private final Set<Long> allowedUserIds;

    @Autowired
    public TelegramAuthorization(
            @Value("${telegram.bot.allowed-chat-ids:}") String allowedChatIdsRaw,
            @Value("${telegram.bot.allowed-user-ids:}") String allowedUserIdsRaw) {
        this.allowedChatIds = parseIds(allowedChatIdsRaw);
        this.allowedUserIds = parseIds(allowedUserIdsRaw);
    }

    public boolean isAllowed(long chatId, Long userId) {
        if (allowedChatIds.isEmpty() && allowedUserIds.isEmpty()) {
            return true;
        }
        if (!allowedChatIds.isEmpty() && allowedChatIds.contains(chatId)) {
            return true;
        }
        return !allowedUserIds.isEmpty() && userId != null && allowedUserIds.contains(userId);
    }

    public boolean isRestricted() {
        return !allowedChatIds.isEmpty() || !allowedUserIds.isEmpty();
    }

    private static Set<Long> parseIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(Long::parseLong)
                .collect(Collectors.toUnmodifiableSet());
    }
}
