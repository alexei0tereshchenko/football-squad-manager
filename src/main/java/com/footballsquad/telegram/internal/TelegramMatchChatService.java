package com.footballsquad.telegram.internal;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class TelegramMatchChatService {

    private final TelegramMatchChatRepository repository;

    public TelegramMatchChatService(TelegramMatchChatRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    @Transactional
    public void record(UUID matchId, long chatId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        try {
            var existing = repository.findById(matchId);
            if (existing.isPresent()) {
                existing.get().updateChatId(chatId);
                repository.saveAndFlush(existing.get());
            } else {
                repository.saveAndFlush(
                        TelegramMatchChatEntity.create(matchId, chatId, Instant.now()));
            }
        } catch (DataIntegrityViolationException exception) {
            throw new TelegramStatePersistenceException(
                    "Failed to persist Telegram chat mapping for match: " + matchId,
                    exception
            );
        }
    }

    @Transactional(readOnly = true)
    public Optional<Long> findChatId(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        return repository.findById(matchId)
                .map(TelegramMatchChatEntity::getChatId);
    }

    @Transactional(readOnly = true)
    public Optional<TelegramMatchChatEntity> findByMatchId(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        return repository.findById(matchId);
    }

    @Transactional(readOnly = true)
    public List<TelegramMatchChatEntity> findPendingReminders() {
        return repository.findAllByReminderSentAtIsNull();
    }

    @Transactional
    public void updatePollMessageId(UUID matchId, int messageId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        var entity = repository.findById(matchId)
                .orElseThrow(() -> new IllegalStateException(
                        "Telegram match chat not found for match: " + matchId));
        entity.updatePollMessageId(messageId);
        try {
            repository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException exception) {
            throw new TelegramStatePersistenceException(
                    "Failed to persist Telegram poll message for match: " + matchId,
                    exception
            );
        }
    }

    @Transactional
    public void markReminderSent(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        var entity = repository.findById(matchId)
                .orElseThrow(() -> new IllegalStateException(
                        "Telegram match chat not found for match: " + matchId));
        entity.markReminderSent(Instant.now());
        try {
            repository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException exception) {
            throw new TelegramStatePersistenceException(
                    "Failed to persist Telegram reminder state for match: " + matchId,
                    exception
            );
        }
    }
}
