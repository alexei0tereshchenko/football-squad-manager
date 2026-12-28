package com.footballsquad.telegram.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "telegram_player_bindings")
public class TelegramPlayerBindingEntity {

    @Id
    @Column(name = "telegram_user_id")
    private Long telegramUserId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TelegramPlayerBindingEntity() {
    }

    private TelegramPlayerBindingEntity(long telegramUserId, UUID playerId, Instant createdAt) {
        this.telegramUserId = telegramUserId;
        this.playerId = playerId;
        this.createdAt = createdAt;
    }

    public static TelegramPlayerBindingEntity create(
            long telegramUserId,
            UUID playerId,
            Instant createdAt) {
        Objects.requireNonNull(playerId, "playerId must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        return new TelegramPlayerBindingEntity(telegramUserId, playerId, createdAt);
    }

    public long getTelegramUserId() {
        return telegramUserId;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
