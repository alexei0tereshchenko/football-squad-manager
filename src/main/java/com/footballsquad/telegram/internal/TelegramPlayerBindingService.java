package com.footballsquad.telegram.internal;

import com.footballsquad.player.CreatePlayerCommand;
import com.footballsquad.player.PlayerService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class TelegramPlayerBindingService {

    private static final String PLAYER_UNIQUE_CONSTRAINT = "uq_telegram_player_bindings_player";
    private static final String TELEGRAM_USER_PRIMARY_KEY = "telegram_player_bindings_pkey";

    private final TelegramPlayerBindingRepository repository;
    private final PlayerService playerService;

    public TelegramPlayerBindingService(
            TelegramPlayerBindingRepository repository,
            PlayerService playerService) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.playerService = Objects.requireNonNull(playerService, "playerService must not be null");
    }

    @Transactional(readOnly = true)
    public Optional<UUID> findPlayerId(long telegramUserId) {
        return repository.findById(telegramUserId)
                .map(TelegramPlayerBindingEntity::getPlayerId);
    }

    @Transactional(readOnly = true)
    public Optional<Long> findTelegramUserId(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId must not be null");
        return repository.findByPlayerId(playerId)
                .map(TelegramPlayerBindingEntity::getTelegramUserId);
    }

    @Transactional
    public UUID registerOrBind(long telegramUserId, String firstName, String lastName) {
        Objects.requireNonNull(firstName, "firstName must not be null");
        Objects.requireNonNull(lastName, "lastName must not be null");

        var existing = repository.findById(telegramUserId);
        if (existing.isPresent()) {
            return existing.get().getPlayerId();
        }

        var normalizedFirstName = firstName.trim();
        var normalizedLastName = lastName.trim();
        var matches = playerService.findAllByFullName(normalizedFirstName, normalizedLastName);
        if (matches.size() > 1) {
            throw new AmbiguousPlayerNameException(
                    normalizedFirstName, normalizedLastName, matches.size());
        }

        UUID playerId;
        if (matches.isEmpty()) {
            try {
                playerId = playerService.create(new CreatePlayerCommand(
                        normalizedFirstName, normalizedLastName, null)).id();
            } catch (DataIntegrityViolationException exception) {
                throw new TelegramStatePersistenceException(
                        "Failed to create player while registering Telegram user: " + telegramUserId,
                        exception
                );
            }
        } else {
            playerId = matches.get(0).id();
        }

        try {
            repository.saveAndFlush(TelegramPlayerBindingEntity.create(
                    telegramUserId, playerId, Instant.now()));
        } catch (DataIntegrityViolationException exception) {
            if (isBindingConflict(exception)) {
                throw new PlayerAlreadyBoundException(playerId, telegramUserId, exception);
            }
            throw new TelegramStatePersistenceException(
                    "Failed to persist Telegram player binding for user: " + telegramUserId,
                    exception
            );
        }
        return playerId;
    }

    private static boolean isBindingConflict(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            var message = cause.getMessage();
            if (message == null) {
                continue;
            }
            var normalized = message.toLowerCase(Locale.ROOT);
            if (normalized.contains(PLAYER_UNIQUE_CONSTRAINT)
                    || normalized.contains(TELEGRAM_USER_PRIMARY_KEY)) {
                return true;
            }
            if (normalized.contains("telegram_player_bindings")
                    && (normalized.contains("duplicate key")
                    || normalized.contains("unique constraint")
                    || normalized.contains("already exists"))) {
                return true;
            }
        }
        return false;
    }
}
