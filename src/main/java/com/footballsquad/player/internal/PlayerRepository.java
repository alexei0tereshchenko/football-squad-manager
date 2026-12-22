package com.footballsquad.player.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface PlayerRepository extends JpaRepository<PlayerEntity, UUID> {

    boolean existsByTelegramUsername(String telegramUsername);
}
