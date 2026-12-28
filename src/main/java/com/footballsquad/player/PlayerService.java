package com.footballsquad.player;

import com.footballsquad.player.internal.PlayerEntity;
import com.footballsquad.player.internal.PlayerRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class PlayerService {

    private static final String TELEGRAM_USERNAME_CONSTRAINT = "idx_players_telegram_username";

    private final PlayerRepository playerRepository;
    private final ApplicationEventPublisher eventPublisher;

    public PlayerService(PlayerRepository playerRepository, ApplicationEventPublisher eventPublisher) {
        this.playerRepository = playerRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public Player create(CreatePlayerCommand command) {
        var player = new Player(
                UUID.randomUUID(),
                command.firstName(),
                command.lastName(),
                command.telegramUsername()
        );
        if (player.telegramUsername() != null
                && playerRepository.existsByTelegramUsername(player.telegramUsername())) {
            throw new DuplicateTelegramUsernameException(player.telegramUsername());
        }
        try {
            playerRepository.save(PlayerEntity.from(player));
            playerRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            if (isTelegramUsernameUniqueViolation(exception)) {
                throw new DuplicateTelegramUsernameException(player.telegramUsername(), exception);
            }
            throw exception;
        }
        publishAfterCommit(new PlayerCreatedEvent(
                player.id(),
                player.firstName(),
                player.lastName(),
                player.telegramUsername()
        ));
        return player;
    }

    @Transactional(readOnly = true)
    public Optional<Player> findById(UUID id) {
        Objects.requireNonNull(id, "id must not be null");
        return playerRepository.findById(id).map(PlayerEntity::toPlayer);
    }

    /**
     * Finds players whose first and last names match the supplied values.
     * Inputs are trimmed and compared case-insensitively against the stored names,
     * which are also trimmed.
     */
    @Transactional(readOnly = true)
    public List<Player> findAllByFullName(String firstName, String lastName) {
        Objects.requireNonNull(firstName, "firstName must not be null");
        Objects.requireNonNull(lastName, "lastName must not be null");
        return playerRepository.findByFirstNameAndLastName(
                        firstName.trim(),
                        lastName.trim()
                ).stream()
                .map(PlayerEntity::toPlayer)
                .toList();
    }

    private void publishAfterCommit(PlayerCreatedEvent event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    eventPublisher.publishEvent(event);
                }
            });
        } else {
            eventPublisher.publishEvent(event);
        }
    }

    private static boolean isTelegramUsernameUniqueViolation(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            var message = cause.getMessage();
            if (message == null) {
                continue;
            }
            var normalized = message.toLowerCase(Locale.ROOT);
            if (normalized.contains(TELEGRAM_USERNAME_CONSTRAINT)) {
                return true;
            }
            if (normalized.contains("telegram_username")
                    && (normalized.contains("duplicate key")
                    || normalized.contains("unique constraint")
                    || normalized.contains("already exists"))) {
                return true;
            }
        }
        return false;
    }
}
