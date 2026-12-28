package com.footballsquad.telegram.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "telegram_match_chats")
public class TelegramMatchChatEntity {

    @Id
    @Column(name = "match_id")
    private UUID matchId;

    @Column(name = "chat_id", nullable = false)
    private long chatId;

    @Column(name = "poll_message_id")
    private Integer pollMessageId;

    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TelegramMatchChatEntity() {
    }

    private TelegramMatchChatEntity(UUID matchId, long chatId, Instant createdAt) {
        this.matchId = matchId;
        this.chatId = chatId;
        this.createdAt = createdAt;
    }

    public static TelegramMatchChatEntity create(UUID matchId, long chatId, Instant createdAt) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        return new TelegramMatchChatEntity(matchId, chatId, createdAt);
    }

    static TelegramMatchChatEntity rehydrate(
            UUID matchId,
            long chatId,
            Integer pollMessageId,
            Instant reminderSentAt,
            Instant createdAt) {
        var entity = new TelegramMatchChatEntity(
                Objects.requireNonNull(matchId, "matchId must not be null"),
                chatId,
                Objects.requireNonNull(createdAt, "createdAt must not be null"));
        entity.pollMessageId = pollMessageId;
        entity.reminderSentAt = reminderSentAt;
        return entity;
    }

    void markReminderSent(Instant reminderSentAt) {
        this.reminderSentAt = Objects.requireNonNull(
                reminderSentAt, "reminderSentAt must not be null");
    }

    public UUID getMatchId() {
        return matchId;
    }

    public long getChatId() {
        return chatId;
    }

    public Integer getPollMessageId() {
        return pollMessageId;
    }

    public Instant getReminderSentAt() {
        return reminderSentAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
