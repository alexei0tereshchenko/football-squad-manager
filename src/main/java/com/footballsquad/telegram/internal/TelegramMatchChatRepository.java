package com.footballsquad.telegram.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TelegramMatchChatRepository extends JpaRepository<TelegramMatchChatEntity, UUID> {

    List<TelegramMatchChatEntity> findAllByReminderSentAtIsNull();
}
