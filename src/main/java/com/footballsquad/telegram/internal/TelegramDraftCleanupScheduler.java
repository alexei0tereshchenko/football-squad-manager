package com.footballsquad.telegram.internal;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
@ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = false)
public class TelegramDraftCleanupScheduler {

    private final TelegramWizard wizard;
    private final ObjectProvider<TelegramMessageSender> senderProvider;

    public TelegramDraftCleanupScheduler(
            TelegramWizard wizard,
            ObjectProvider<TelegramMessageSender> senderProvider) {
        this.wizard = Objects.requireNonNull(wizard, "wizard must not be null");
        this.senderProvider = Objects.requireNonNull(senderProvider, "senderProvider must not be null");
    }

    @Scheduled(fixedDelayString = "${telegram.wizard.cleanup-interval:PT5M}")
    public void cleanupExpired() {
        wizard.expireDrafts(senderProvider.getIfAvailable());
    }
}
