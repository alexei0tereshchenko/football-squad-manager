package com.footballsquad.telegram.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TelegramPlayerBindingRepository
        extends JpaRepository<TelegramPlayerBindingEntity, Long> {

    Optional<TelegramPlayerBindingEntity> findByPlayerId(UUID playerId);
}
