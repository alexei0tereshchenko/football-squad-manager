package com.footballsquad.telegram.internal;

import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.MatchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

@Service
public class TelegramCommandHandler {

    private static final Logger log = LoggerFactory.getLogger(TelegramCommandHandler.class);

    private final MatchService matchService;
    private final MessageSource messages;
    private final String botUsername;
    private final Locale locale = Locale.forLanguageTag("ru");

    public TelegramCommandHandler(
            MatchService matchService,
            @Qualifier("telegramMessageSource") MessageSource messages,
            @Value("${telegram.bot.username}") String botUsername) {
        this.matchService = Objects.requireNonNull(matchService, "matchService must not be null");
        this.messages = Objects.requireNonNull(messages, "messages must not be null");
        this.botUsername = botUsername == null ? "" : botUsername.trim().toLowerCase(Locale.ROOT);
    }

    public Optional<String> handle(String commandText, long chatId) {
        if (commandText == null || commandText.isBlank()) {
            return Optional.empty();
        }

        log.debug("Telegram command in chat {}: {}", chatId, commandText);

        var trimmed = commandText.trim();
        var separator = firstWhitespace(trimmed);
        var command = separator < 0 ? trimmed : trimmed.substring(0, separator);
        var arguments = separator < 0 ? "" : trimmed.substring(separator).trim();
        var botSuffixIndex = command.indexOf('@');
        if (botSuffixIndex >= 0) {
            var suffix = command.substring(botSuffixIndex + 1);
            if (botUsername.isEmpty() || suffix.isEmpty()
                    || !botUsername.equals(suffix.toLowerCase(Locale.ROOT))) {
                return Optional.empty();
            }
            command = command.substring(0, botSuffixIndex);
        }

        return switch (command) {
            case "/start" -> Optional.of(msg("start.welcome"));
            case "/create_match" -> Optional.of(handleCreateMatch(arguments));
            default -> Optional.empty();
        };
    }

    private String msg(String key, Object... args) {
        return messages.getMessage(key, args, locale);
    }

    /**
     * Handles validation errors from {@code MatchService.create} without exposing details.
     * Domain validation errors ({@link IllegalArgumentException}) are mapped to a single
     * generic {@code create_match.failed} reply. We intentionally do not echo the raw
     * exception message to Telegram users, to avoid leaking internal details; specific
     * validation feedback for each constraint is not exposed.
     */
    private String handleCreateMatch(String arguments) {
        var command = parseCreateMatchCommand(arguments);
        if (command.isEmpty()) {
            return msg("create_match.usage");
        }

        try {
            var match = matchService.create(command.get());
            return msg("create_match.success", match.id());
        } catch (IllegalArgumentException ex) {
            log.warn("Failed to create match from create_match command: {}", ex.getMessage());
            return msg("create_match.failed");
        }
    }

    /**
     * Parses the {@code /create_match} arguments using the grammar
     * {@code create_match <ISO-8601 local datetime> "<location>" <maxPlayers>}.
     * The location must be double-quoted and may contain spaces; quotes may be escaped as {@code \"}.
     * Malformed arguments, unclosed quotes, a trailing backslash, or a non-positive player count
     * produce an empty result.
     */
    private static Optional<CreateMatchCommand> parseCreateMatchCommand(String arguments) {
        var tokens = parseArguments(arguments);
        if (tokens == null || tokens.size() != 3 || !tokens.get(1).quoted()) {
            return Optional.empty();
        }

        try {
            var scheduledAt = LocalDateTime.parse(tokens.get(0).value());
            var location = tokens.get(1).value().trim();
            if (location.isEmpty()) {
                return Optional.empty();
            }
            var maxPlayers = Integer.parseInt(tokens.get(2).value());
            if (maxPlayers <= 0) {
                return Optional.empty();
            }
            return Optional.of(new CreateMatchCommand(scheduledAt, location, maxPlayers));
        } catch (DateTimeParseException | NumberFormatException exception) {
            return Optional.empty();
        }
    }

    private static int firstWhitespace(String value) {
        for (var index = 0; index < value.length(); index++) {
            if (Character.isWhitespace(value.charAt(index))) {
                return index;
            }
        }
        return -1;
    }

    private static List<Token> parseArguments(String input) {
        var tokens = new ArrayList<Token>();
        var index = 0;
        var length = input.length();

        while (index < length) {
            while (index < length && Character.isWhitespace(input.charAt(index))) {
                index++;
            }
            if (index >= length) {
                break;
            }

            if (input.charAt(index) == '"') {
                index++;
                var value = new StringBuilder();
                var closed = false;
                while (index < length) {
                    var character = input.charAt(index++);
                    if (character == '\\') {
                        if (index >= length) {
                            return null;
                        }
                        var escaped = input.charAt(index++);
                        if (escaped == '"' || escaped == '\\') {
                            value.append(escaped);
                        } else {
                            value.append('\\').append(escaped);
                        }
                        continue;
                    }
                    if (character == '"') {
                        closed = true;
                        break;
                    }
                    value.append(character);
                }
                if (!closed) {
                    return null;
                }
                if (index < length && !Character.isWhitespace(input.charAt(index))) {
                    return null;
                }
                tokens.add(new Token(value.toString(), true));
            } else {
                var start = index;
                while (index < length && !Character.isWhitespace(input.charAt(index))) {
                    index++;
                }
                tokens.add(new Token(input.substring(start, index), false));
            }
        }

        return tokens;
    }

    private record Token(String value, boolean quoted) {
    }
}
