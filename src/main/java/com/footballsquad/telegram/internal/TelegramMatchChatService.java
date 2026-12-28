package com.footballsquad.telegram.internal;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class TelegramMatchChatService {

    private static final RowMapper<TelegramMatchChatEntity> ROW_MAPPER =
            (resultSet, rowNumber) -> mapRow(resultSet);

    private final TelegramMatchChatRepository repository;
    private final JdbcClient jdbcClient;
    private final Clock clock;

    public TelegramMatchChatService(
            TelegramMatchChatRepository repository,
            JdbcClient jdbcClient,
            Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.jdbcClient = Objects.requireNonNull(jdbcClient, "jdbcClient must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Transactional
    public void record(UUID matchId, long chatId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        try {
            jdbcClient.sql("""
                    INSERT INTO telegram_match_chats (match_id, chat_id)
                    VALUES (:matchId, :chatId)
                    ON CONFLICT (match_id) DO UPDATE SET chat_id = EXCLUDED.chat_id
                    """)
                    .param("matchId", matchId)
                    .param("chatId", chatId)
                    .update();
        } catch (DataAccessException exception) {
            throw new TelegramStatePersistenceException(
                    "Failed to persist Telegram chat mapping for match: " + matchId,
                    exception
            );
        }
    }

    @Transactional
    public void upsertWithPollMessage(UUID matchId, long chatId, int pollMessageId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        try {
            jdbcClient.sql("""
                    INSERT INTO telegram_match_chats (match_id, chat_id, poll_message_id)
                    VALUES (:matchId, :chatId, :pollMessageId)
                    ON CONFLICT (match_id) DO UPDATE
                    SET chat_id = EXCLUDED.chat_id,
                        poll_message_id = EXCLUDED.poll_message_id
                    """)
                    .param("matchId", matchId)
                    .param("chatId", chatId)
                    .param("pollMessageId", pollMessageId)
                    .update();
        } catch (DataAccessException exception) {
            throw new TelegramStatePersistenceException(
                    "Failed to persist Telegram poll message for match: " + matchId,
                    exception
            );
        }
    }

    @Transactional(readOnly = true)
    public Optional<Long> findChatId(UUID matchId) {
        return findByMatchId(matchId).map(TelegramMatchChatEntity::getChatId);
    }

    @Transactional(readOnly = true)
    public Optional<TelegramMatchChatEntity> findByMatchId(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        try {
            return jdbcClient.sql("""
                    SELECT match_id, chat_id, poll_message_id, reminder_sent_at, created_at
                    FROM telegram_match_chats
                    WHERE match_id = :matchId
                    """)
                    .param("matchId", matchId)
                    .query(ROW_MAPPER)
                    .optional();
        } catch (DataAccessException exception) {
            throw new TelegramStatePersistenceException(
                    "Failed to load Telegram chat mapping for match: " + matchId,
                    exception
            );
        }
    }

    @Transactional(readOnly = true)
    public List<TelegramMatchChatEntity> findPendingReminders() {
        return repository.findAllByReminderSentAtIsNull();
    }

    @Transactional
    public boolean tryClaimReminder(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        try {
            var claimed = jdbcClient.sql("""
                    UPDATE telegram_match_chats
                    SET reminder_sent_at = NOW()
                    WHERE match_id = :matchId AND reminder_sent_at IS NULL
                    RETURNING match_id
                    """)
                    .param("matchId", matchId)
                    .query((resultSet, rowNumber) ->
                            resultSet.getObject("match_id", UUID.class))
                    .list();
            return claimed.size() == 1;
        } catch (DataAccessException exception) {
            throw new TelegramStatePersistenceException(
                    "Failed to claim Telegram reminder for match: " + matchId,
                    exception
            );
        }
    }

    @Transactional
    public void releaseReminderClaim(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        try {
            jdbcClient.sql("""
                    UPDATE telegram_match_chats
                    SET reminder_sent_at = NULL
                    WHERE match_id = :matchId
                    """)
                    .param("matchId", matchId)
                    .update();
        } catch (DataAccessException exception) {
            throw new TelegramStatePersistenceException(
                    "Failed to release Telegram reminder claim for match: " + matchId,
                    exception
            );
        }
    }

    @Transactional
    public void markReminderSent(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        int updated;
        try {
            updated = jdbcClient.sql("""
                    UPDATE telegram_match_chats
                    SET reminder_sent_at = :reminderSentAt
                    WHERE match_id = :matchId
                    """)
                    .param(
                            "reminderSentAt",
                            OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                    .param("matchId", matchId)
                    .update();
        } catch (DataAccessException exception) {
            throw new TelegramStatePersistenceException(
                    "Failed to persist Telegram reminder state for match: " + matchId,
                    exception
            );
        }
        if (updated == 0) {
            throw new IllegalStateException(
                    "Telegram match chat not found for match: " + matchId);
        }
    }

    private static TelegramMatchChatEntity mapRow(ResultSet resultSet) throws SQLException {
        return TelegramMatchChatEntity.rehydrate(
                resultSet.getObject("match_id", UUID.class),
                resultSet.getLong("chat_id"),
                resultSet.getObject("poll_message_id", Integer.class),
                instant(resultSet, "reminder_sent_at"),
                instant(resultSet, "created_at"));
    }

    private static Instant instant(ResultSet resultSet, String column) throws SQLException {
        var value = resultSet.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
