package com.footballsquad.telegram.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Enforces the Telegram bot access whitelist.
 *
 * <p>When both chat and user whitelists are configured, matching <em>either</em> the chat
 * or the user is sufficient (logical OR); configuring both does not narrow access.</p>
 *
 * <p>Authorization is fail-closed: when the bot is enabled and both whitelists are empty,
 * startup fails unless {@code telegram.bot.allow-all=true} is configured as an explicit
 * open-mode fallback.</p>
 */
@Component
@ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = false)
public class TelegramAuthorization {

    private static final Logger log = LoggerFactory.getLogger(TelegramAuthorization.class);

    private final Set<Long> allowedChatIds;
    private final Set<Long> allowedUserIds;
    private final boolean allowAll;

    @Autowired
    public TelegramAuthorization(
            @Value("${telegram.bot.allowed-chat-ids:}") String allowedChatIdsRaw,
            @Value("${telegram.bot.allowed-user-ids:}") String allowedUserIdsRaw,
            @Value("${telegram.bot.allow-all:false}") boolean allowAll,
            @Value("${telegram.bot.enabled:false}") boolean enabled) {
        this.allowAll = allowAll;
        if (!enabled) {
            this.allowedChatIds = Set.of();
            this.allowedUserIds = Set.of();
            return;
        }
        this.allowedChatIds = parseIds(allowedChatIdsRaw, "telegram.bot.allowed-chat-ids");
        this.allowedUserIds = parseIds(allowedUserIdsRaw, "telegram.bot.allowed-user-ids");
        if (allowedChatIds.isEmpty() && allowedUserIds.isEmpty()) {
            if (!allowAll) {
                throw new IllegalStateException(
                        "Telegram bot is enabled but no allowed-chat-ids or allowed-user-ids are configured. "
                                + "Set TELEGRAM_BOT_ALLOW_ALL=true to run the bot without access restrictions "
                                + "(not recommended for group chats), or configure a whitelist.");
            }
            log.warn("Telegram bot is running with TELEGRAM_BOT_ALLOW_ALL=true; "
                    + "any chat/user can execute commands.");
        }
    }

    public TelegramAuthorization(String allowedChatIdsRaw, String allowedUserIdsRaw, boolean allowAll) {
        this(allowedChatIdsRaw, allowedUserIdsRaw, allowAll, true);
    }

    public TelegramAuthorization(String allowedChatIdsRaw, String allowedUserIdsRaw) {
        this(allowedChatIdsRaw, allowedUserIdsRaw, false, true);
    }

    /**
     * Returns whether the given chat/user pair is allowed to execute commands.
     * Matching either configured whitelist is sufficient (logical OR).
     */
    public boolean isAllowed(long chatId, Long userId) {
        if (allowAll && allowedChatIds.isEmpty() && allowedUserIds.isEmpty()) {
            return true;
        }
        if (!allowedChatIds.isEmpty() && allowedChatIds.contains(chatId)) {
            return true;
        }
        return !allowedUserIds.isEmpty() && userId != null && allowedUserIds.contains(userId);
    }

    private static Set<Long> parseIds(String raw, String propertyName) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        var result = new LinkedHashSet<Long>();
        Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(entry -> !entry.isEmpty())
                .forEach(entry -> {
                    try {
                        result.add(Long.parseLong(entry));
                    } catch (NumberFormatException exception) {
                        throw new IllegalArgumentException(
                                "Invalid Telegram whitelist entry '" + entry + "' in " + propertyName, exception);
                    }
                });
        return Set.copyOf(result);
    }
}
