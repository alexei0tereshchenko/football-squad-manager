package com.footballsquad.telegram.internal;

import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = false)
@ConditionalOnProperty(name = "telegram.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class TelegramMatchReminderScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(TelegramMatchReminderScheduler.class);
    private static final Duration REMINDER_WINDOW = Duration.ofHours(1);

    private final TelegramMatchChatService chatService;
    private final MatchService matchService;
    private final TelegramMatchNotificationService notificationService;
    private final ObjectProvider<TelegramMessageSender> senderProvider;
    private final Clock clock;

    public TelegramMatchReminderScheduler(
            TelegramMatchChatService chatService,
            MatchService matchService,
            TelegramMatchNotificationService notificationService,
            ObjectProvider<TelegramMessageSender> senderProvider,
            Clock clock) {
        this.chatService = Objects.requireNonNull(chatService, "chatService must not be null");
        this.matchService = Objects.requireNonNull(matchService, "matchService must not be null");
        this.notificationService = Objects.requireNonNull(
                notificationService, "notificationService must not be null");
        this.senderProvider = Objects.requireNonNull(
                senderProvider, "senderProvider must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Scheduled(fixedDelayString = "${telegram.reminder.check-interval:PT5M}")
    public void checkReminders() {
        var sender = senderProvider.getIfAvailable();
        if (sender == null) {
            log.warn("Cannot check Telegram match reminders: Telegram sender is unavailable");
            return;
        }
        var now = LocalDateTime.now(clock);
        for (var row : chatService.findPendingReminders()) {
            try {
                var match = matchService.findById(row.getMatchId()).orElse(null);
                if (match == null || !shouldRemind(now, match, row)) {
                    continue;
                }
                if (!chatService.tryClaimReminder(match.id())) {
                    continue;
                }
                try {
                    notificationService.sendReminder(match.id(), row.getChatId(), sender);
                } catch (RuntimeException exception) {
                    log.warn(
                            "Failed to send Telegram reminder for match {} to chat {}",
                            match.id(),
                            row.getChatId(),
                            exception);
                    releaseClaimBestEffort(match.id());
                    continue;
                }
            } catch (RuntimeException exception) {
                log.error(
                        "Failed to process Telegram reminder for match {}",
                        row.getMatchId(),
                        exception);
            }
        }
    }

    private void releaseClaimBestEffort(UUID matchId) {
        try {
            chatService.releaseReminderClaim(matchId);
        } catch (RuntimeException exception) {
            log.warn(
                    "Failed to release Telegram reminder claim for match {}",
                    matchId,
                    exception);
        }
    }

    boolean shouldRemind(LocalDateTime now, Match match, TelegramMatchChatEntity row) {
        if (match == null || row == null) {
            return false;
        }
        if (row.getReminderSentAt() != null) {
            return false;
        }
        if (match.status() != MatchStatus.SCHEDULED) {
            return false;
        }
        var untilStart = Duration.between(now, match.scheduledAt());
        if (untilStart.isNegative() || untilStart.isZero()) {
            return false;
        }
        return untilStart.compareTo(REMINDER_WINDOW) <= 0;
    }
}
