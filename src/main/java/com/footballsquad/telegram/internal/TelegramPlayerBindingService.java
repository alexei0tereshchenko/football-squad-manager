package com.footballsquad.telegram.internal;

import com.footballsquad.player.CreatePlayerCommand;
import com.footballsquad.player.PlayerService;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.time.Clock;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class TelegramPlayerBindingService {

    private static final String PLAYER_UNIQUE_CONSTRAINT = "uq_telegram_player_bindings_player";
    private static final String TELEGRAM_USER_PRIMARY_KEY = "telegram_player_bindings_pkey";
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private final TelegramPlayerBindingRepository repository;
    private final PlayerService playerService;
    private final JdbcClient jdbcClient;
    private final Clock clock;

    public TelegramPlayerBindingService(
            TelegramPlayerBindingRepository repository,
            PlayerService playerService,
            JdbcClient jdbcClient,
            Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.playerService = Objects.requireNonNull(playerService, "playerService must not be null");
        this.jdbcClient = Objects.requireNonNull(jdbcClient, "jdbcClient must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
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

        var existingPlayerId = findPlayerId(telegramUserId);
        if (existingPlayerId.isPresent()) {
            return existingPlayerId.get();
        }

        var normalizedFirstName = firstName.trim();
        var normalizedLastName = lastName.trim();
        var nameKey = normalizedFirstName.toLowerCase(Locale.ROOT)
                + "|"
                + normalizedLastName.toLowerCase(Locale.ROOT);
        jdbcClient.sql("SELECT pg_advisory_xact_lock(hashtext(:nameKey))")
                .param("nameKey", nameKey)
                .query((rs, rowNum) -> 1)
                .list();

        existingPlayerId = findPlayerId(telegramUserId);
        if (existingPlayerId.isPresent()) {
            return existingPlayerId.get();
        }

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
                    telegramUserId, playerId, clock.instant()));
        } catch (DataIntegrityViolationException exception) {
            var constraintName = findConstraintName(exception);
            if (TELEGRAM_USER_PRIMARY_KEY.equals(constraintName)) {
                var reboundPlayerId = findPlayerId(telegramUserId);
                if (reboundPlayerId.isPresent()) {
                    return reboundPlayerId.get();
                }
                throw new TelegramStatePersistenceException(
                        "Failed to persist Telegram player binding for user: " + telegramUserId,
                        exception
                );
            }
            if (PLAYER_UNIQUE_CONSTRAINT.equals(constraintName)) {
                throw new PlayerAlreadyBoundException(playerId, telegramUserId, exception);
            }
            throw new TelegramStatePersistenceException(
                    "Failed to persist Telegram player binding for user: " + telegramUserId,
                    exception
            );
        }
        return playerId;
    }

    private static String findConstraintName(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraintViolation) {
                var constraintName = normalizeConstraintName(
                        constraintViolation.getConstraintName());
                if (TELEGRAM_USER_PRIMARY_KEY.equals(constraintName)) {
                    return TELEGRAM_USER_PRIMARY_KEY;
                }
                if (PLAYER_UNIQUE_CONSTRAINT.equals(constraintName)) {
                    return PLAYER_UNIQUE_CONSTRAINT;
                }
            }
            if (cause instanceof SQLException sqlException
                    && UNIQUE_VIOLATION_SQL_STATE.equals(sqlException.getSQLState())) {
                var message = sqlException.getMessage();
                if (message != null) {
                    var normalized = message.toLowerCase(Locale.ROOT);
                    if (normalized.contains(TELEGRAM_USER_PRIMARY_KEY)) {
                        return TELEGRAM_USER_PRIMARY_KEY;
                    }
                    if (normalized.contains(PLAYER_UNIQUE_CONSTRAINT)) {
                        return PLAYER_UNIQUE_CONSTRAINT;
                    }
                }
            }
        }
        return null;
    }

    private static String normalizeConstraintName(String name) {
        if (name == null) {
            return null;
        }
        return name.replace("\"", "").trim().toLowerCase(Locale.ROOT);
    }
}
