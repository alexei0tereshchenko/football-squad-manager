package com.footballsquad.telegram.internal;

import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.MatchService;
import com.footballsquad.player.PlayerService;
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
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class TelegramCommandHandler {

    private static final Logger log = LoggerFactory.getLogger(TelegramCommandHandler.class);

    private final MatchService matchService;
    private final PlayerService playerService;
    private final TelegramPlayerBindingService bindingService;
    private final MessageSource messages;
    private final String botUsername;

    public TelegramCommandHandler(
            MatchService matchService,
            PlayerService playerService,
            TelegramPlayerBindingService bindingService,
            @Qualifier("telegramMessageSource") MessageSource messages,
            @Value("${telegram.bot.username:}") String botUsername) {
        this.matchService = Objects.requireNonNull(matchService, "matchService must not be null");
        this.playerService = Objects.requireNonNull(playerService, "playerService must not be null");
        this.bindingService = Objects.requireNonNull(bindingService, "bindingService must not be null");
        this.messages = Objects.requireNonNull(messages, "messages must not be null");
        this.botUsername = TelegramCommandParser.normalizeBotUsername(botUsername);
    }

    public Optional<String> handle(String commandText, long chatId) {
        return handle(commandText, chatId, chatId);
    }

    public Optional<String> handle(String commandText, long chatId, long userId) {
        if (commandText == null || commandText.isBlank()) {
            return Optional.empty();
        }

        log.debug("Telegram command in chat {} from user {}: {}", chatId, userId, commandText);

        var parsed = TelegramCommandParser.parse(commandText, botUsername);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }

        return switch (parsed.get().name()) {
            case "/start" -> Optional.of(msg("start.welcome"));
            case "/create_match" -> Optional.of(handleCreateMatch(parsed.get().args()));
            case "/register" -> Optional.of(handleRegister(userId, parsed.get().args()));
            case "/whoami" -> Optional.of(handleWhoami(userId));
            default -> Optional.empty();
        };
    }

    private String msg(String key, Object... args) {
        return messages.getMessage(key, args, TelegramLocale.TELEGRAM_LOCALE);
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

    private String handleRegister(long userId, String arguments) {
        var boundPlayerId = bindingService.findPlayerId(userId);
        if (boundPlayerId.isPresent()) {
            return formatAlreadyBound(boundPlayerId.get());
        }

        var nameParts = parseRegisterArguments(arguments);
        if (nameParts.isEmpty()) {
            return msg("register.usage");
        }

        var firstName = nameParts.get().get(0);
        var lastName = nameParts.get().get(1);
        try {
            bindingService.registerOrBind(userId, firstName, lastName);
            return msg("register.success", firstName, lastName);
        } catch (AmbiguousPlayerNameException ex) {
            log.warn(
                    "Ambiguous player name during Telegram registration for user {}: {} {} ({} matches)",
                    userId, firstName, lastName, ex.count());
            return msg("register.ambiguous", ex.count());
        } catch (PlayerAlreadyBoundException ex) {
            log.warn(
                    "Player {} is already bound to another Telegram user during registration for user {}",
                    ex.playerId(), userId);
            return msg("register.player_already_bound");
        } catch (RuntimeException ex) {
            log.warn(
                    "Failed to register Telegram user {} as {} {}",
                    userId, firstName, lastName, ex);
            return msg("register.failed");
        }
    }

    private String handleWhoami(long userId) {
        var boundPlayerId = bindingService.findPlayerId(userId);
        if (boundPlayerId.isEmpty()) {
            return msg("whoami.not_bound");
        }

        return playerService.findById(boundPlayerId.get())
                .map(player -> msg("whoami.bound", player.firstName(), player.lastName()))
                .orElseGet(() -> {
                    log.warn(
                            "Telegram user {} is bound to missing player {}",
                            userId, boundPlayerId.get());
                    return msg("whoami.not_bound");
                });
    }

    private String formatAlreadyBound(UUID playerId) {
        return playerService.findById(playerId)
                .map(player -> msg(
                        "register.already_bound",
                        player.firstName(),
                        player.lastName()))
                .orElseGet(() -> {
                    log.warn("Telegram binding references missing player {}", playerId);
                    return msg("register.failed");
                });
    }

    private static Optional<List<String>> parseRegisterArguments(String arguments) {
        if (arguments == null || arguments.isBlank()) {
            return Optional.empty();
        }
        var parts = arguments.trim().split("\\s+");
        if (parts.length != 2) {
            return Optional.empty();
        }
        return Optional.of(List.of(parts[0], parts[1]));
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
