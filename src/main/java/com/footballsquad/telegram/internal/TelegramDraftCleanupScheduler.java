package com.footballsquad.telegram.internal;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = false)
@ConditionalOnProperty(name = "telegram.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class TelegramDraftCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(TelegramDraftCleanupScheduler.class);

    private final TelegramWizard wizard;
    private final ObjectProvider<TelegramMessageSender> senderProvider;
    private final long cleanupIntervalMs;

    private ScheduledExecutorService executor;

    public TelegramDraftCleanupScheduler(
            TelegramWizard wizard,
            ObjectProvider<TelegramMessageSender> senderProvider,
            @Value("${telegram.wizard.cleanup-interval:PT5M}") String cleanupInterval) {
        this.wizard = Objects.requireNonNull(wizard, "wizard must not be null");
        this.senderProvider = Objects.requireNonNull(senderProvider, "senderProvider must not be null");
        this.cleanupIntervalMs = Duration.parse(
                Objects.requireNonNull(cleanupInterval, "cleanupInterval must not be null")).toMillis();
    }

    @PostConstruct
    public synchronized void start() {
        if (executor != null) {
            return;
        }
        var scheduledExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "telegram-wizard-cleanup");
            thread.setDaemon(true);
            return thread;
        });
        scheduledExecutor.scheduleWithFixedDelay(
                this::cleanupExpired,
                cleanupIntervalMs,
                cleanupIntervalMs,
                TimeUnit.MILLISECONDS);
        executor = scheduledExecutor;
    }

    @PreDestroy
    public synchronized void shutdown() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    public void cleanupExpired() {
        try {
            wizard.expireDrafts(senderProvider.getIfAvailable());
        } catch (RuntimeException exception) {
            log.warn("Failed to clean up expired Telegram wizard drafts", exception);
        }
    }
}
