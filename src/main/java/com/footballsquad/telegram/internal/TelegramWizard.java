package com.footballsquad.telegram.internal;

import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

@Service
@ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = false)
public class TelegramWizard {

    private static final Logger log = LoggerFactory.getLogger(TelegramWizard.class);
    private static final int LOCK_STRIPES = 64;
    private static final Duration DRAFT_TTL = Duration.ofMinutes(30);
    private static final DateTimeFormatter DATE_BUTTON_FORMATTER = DateTimeFormatter.ofPattern("dd.MM");
    private static final List<String> TIME_OPTIONS = List.of("18:00", "19:00", "20:00", "21:00", "22:00");
    private static final Pattern CUSTOM_TIME_PATTERN = Pattern.compile("^(\\d{1,2}):(\\d{1,2})$");
    private static final int ALLOWED_DAYS_AHEAD = 6;
    private static final Set<LocalTime> PRESET_TIMES = Set.of(
            LocalTime.of(18, 0),
            LocalTime.of(19, 0),
            LocalTime.of(20, 0),
            LocalTime.of(21, 0),
            LocalTime.of(22, 0));

    private final MatchService matchService;
    private final TelegramMatchChatService matchChatService;
    private final TelegramMatchNotificationService notificationService;
    private final MessageSource messages;
    private final Clock clock;
    // In-memory wizard drafts keyed by (chatId, userId), with a 30-minute TTL.
    // Updates to a single draft are synchronized; confirmation is atomic to prevent duplicate matches.
    private final Map<DraftKey, Draft> drafts = new ConcurrentHashMap<>();
    private final Object[] startLocks = new Object[LOCK_STRIPES];

    {
        for (int i = 0; i < LOCK_STRIPES; i++) {
            startLocks[i] = new Object();
        }
    }

    private Object startLockFor(DraftKey key) {
        return startLocks[Math.floorMod(key.hashCode(), LOCK_STRIPES)];
    }

    public TelegramWizard(
            MatchService matchService,
            TelegramMatchChatService matchChatService,
            TelegramMatchNotificationService notificationService,
            @Qualifier("telegramMessageSource") MessageSource messages,
            Clock clock) {
        this.matchService = Objects.requireNonNull(matchService, "matchService must not be null");
        this.matchChatService = Objects.requireNonNull(
                matchChatService, "matchChatService must not be null");
        this.notificationService = Objects.requireNonNull(
                notificationService, "notificationService must not be null");
        this.messages = Objects.requireNonNull(messages, "messages must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public void start(
            long userId,
            long chatId,
            Integer sourceMessageId,
            TelegramMessageSender sender) {
        var key = new DraftKey(chatId, userId);
        synchronized (startLockFor(key)) {
            var existing = drafts.get(key);
            if (existing != null) {
                boolean confirming;
                boolean removed = false;
                synchronized (existing) {
                    confirming = existing.confirming.get();
                    if (!confirming) {
                        removed = drafts.remove(key, existing);
                    }
                }
                if (confirming) {
                    sendBestEffort(chatId, msg("wizard.confirm_in_progress"), sender);
                    return;
                }
                if (removed) {
                    cleanupDraft(existing, sender);
                }
            }

            var draft = new Draft();
            draft.chatId = chatId;
            draft.sourceMessageId = sourceMessageId;
            draft.step = Step.WAITING_DATE;
            draft.lastActivityAt = clock.instant();
            draft.messageId = sender.sendMessage(chatId, msg("wizard.date.prompt"), dateKeyboard());
            drafts.put(key, draft);
        }
    }

    public void handleCallback(long userId, long chatId, String data, TelegramMessageSender sender) {
        if (data == null) {
            return;
        }
        var key = new DraftKey(chatId, userId);
        var draft = getActiveDraft(key, chatId, sender);
        if (draft == null) {
            return;
        }

        if (data.startsWith("wizard:date:")) {
            int messageId;
            long version;
            LocalDate date;
            boolean hasTimes;
            synchronized (draft) {
                if (drafts.get(key) != draft || draft.step != Step.WAITING_DATE) {
                    return;
                }
                try {
                    date = LocalDate.parse(data.substring("wizard:date:".length()));
                } catch (DateTimeParseException exception) {
                    log.debug("Ignoring malformed wizard date callback: {}", data);
                    return;
                }
                if (!isAllowedDate(date)) {
                    log.debug("Ignoring out-of-range wizard date callback: {}", data);
                    return;
                }
                messageId = draft.messageId;
                hasTimes = hasAllowedTimes(date);
                if (hasTimes) {
                    draft.date = date;
                    draft.step = Step.WAITING_TIME;
                    draft.lastActivityAt = clock.instant();
                    version = ++draft.version;
                } else {
                    version = draft.version;
                }
            }
            if (!isCurrent(key, draft, version)) {
                return;
            }
            if (!hasTimes) {
                sender.editMessageText(
                        chatId, messageId, msg("wizard.no_times_today"), dateKeyboard());
                return;
            }
            sender.editMessageText(chatId, messageId, msg("wizard.time.prompt"), timeKeyboard(date));
            return;
        }

        if ("wizard:time-other".equals(data)) {
            int messageId;
            Integer sourceMessageId;
            long version;
            synchronized (draft) {
                if (drafts.get(key) != draft || draft.step != Step.WAITING_TIME || draft.date == null) {
                    return;
                }
                version = draft.version;
                messageId = draft.messageId;
                sourceMessageId = draft.sourceMessageId;
            }

            Integer newForceReplyMessageId = null;
            try {
                newForceReplyMessageId = sender.sendForceReply(
                        chatId, msg("wizard.time.custom_force_reply"), sourceMessageId);
                sender.editMessageText(
                        chatId, messageId, msg("wizard.time.custom_force_reply"), null);
            } catch (RuntimeException exception) {
                log.warn("Failed to switch Telegram wizard to custom time input in chat {}",
                        chatId, exception);
                deleteForceReplyBestEffort(chatId, newForceReplyMessageId, sender);
                return;
            }

            boolean applied;
            synchronized (draft) {
                applied = drafts.get(key) == draft
                        && draft.step == Step.WAITING_TIME
                        && draft.version == version;
                if (applied) {
                    draft.step = Step.WAITING_TIME_CUSTOM;
                    draft.forceReplyMessageId = newForceReplyMessageId;
                    draft.lastActivityAt = clock.instant();
                    draft.version++;
                }
            }
            if (!applied) {
                deleteForceReplyBestEffort(chatId, newForceReplyMessageId, sender);
            }
            return;
        }

        if (data.startsWith("wizard:time:")) {
            int messageId;
            Integer sourceMessageId;
            long version;
            LocalTime time;
            synchronized (draft) {
                if (drafts.get(key) != draft || draft.step != Step.WAITING_TIME || draft.date == null) {
                    return;
                }
                try {
                    time = LocalTime.parse(data.substring("wizard:time:".length()));
                } catch (DateTimeParseException exception) {
                    log.debug("Ignoring malformed wizard time callback: {}", data);
                    return;
                }
                if (!isAllowedTime(draft.date, time)) {
                    log.debug("Ignoring unsupported or past wizard time callback: {}", data);
                    return;
                }
                version = draft.version;
                messageId = draft.messageId;
                sourceMessageId = draft.sourceMessageId;
            }

            Integer newForceReplyMessageId = null;
            try {
                newForceReplyMessageId = sender.sendForceReply(
                        chatId, msg("wizard.location.force_reply"), sourceMessageId);
                sender.editMessageText(chatId, messageId, msg("wizard.location.prompt"), null);
            } catch (RuntimeException exception) {
                log.warn("Failed to advance Telegram wizard time selection in chat {}",
                        chatId, exception);
                deleteForceReplyBestEffort(chatId, newForceReplyMessageId, sender);
                return;
            }

            boolean applied;
            synchronized (draft) {
                applied = drafts.get(key) == draft
                        && draft.step == Step.WAITING_TIME
                        && draft.version == version;
                if (applied) {
                    draft.time = time;
                    draft.step = Step.WAITING_LOCATION;
                    draft.forceReplyMessageId = newForceReplyMessageId;
                    draft.lastActivityAt = clock.instant();
                    draft.version++;
                }
            }
            if (!applied) {
                deleteForceReplyBestEffort(chatId, newForceReplyMessageId, sender);
            }
            return;
        }

        if ("wizard:confirm".equals(data)) {
            handleConfirm(key, chatId, draft, sender);
            return;
        }

        if ("wizard:cancel".equals(data)) {
            cancel(userId, chatId, sender);
        }
    }

    public void handleText(long userId, long chatId, String text, TelegramMessageSender sender) {
        var key = new DraftKey(chatId, userId);
        var draft = getActiveDraft(key, chatId, sender);
        if (draft == null) {
            return;
        }

        var normalized = text == null ? "" : text.trim();
        Step step;
        int messageId;
        Integer oldForceReplyMessageId;
        long version;
        LocalDate date;
        LocalTime time;
        String location;
        Integer sourceMessageId;

        synchronized (draft) {
            if (drafts.get(key) != draft) {
                return;
            }
            step = draft.step;
            messageId = draft.messageId;
            oldForceReplyMessageId = draft.forceReplyMessageId;
            version = draft.version;
            date = draft.date;
            time = draft.time;
            location = draft.location;
            sourceMessageId = draft.sourceMessageId;
        }

        if (step == Step.WAITING_TIME_CUSTOM) {
            LocalTime customTime = parseCustomTime(normalized);
            if (customTime == null || isPastCustomTime(date, customTime)) {
                retryWithForceReply(
                        key, draft, version, Step.WAITING_TIME_CUSTOM, chatId,
                        oldForceReplyMessageId, msg("wizard.invalid_time"), sender);
                return;
            }

            Integer newForceReplyMessageId = null;
            try {
                newForceReplyMessageId = sender.sendForceReply(
                        chatId, msg("wizard.location.force_reply"), sourceMessageId);
                sender.editMessageText(
                        chatId, messageId, msg("wizard.location.prompt"), null);
            } catch (RuntimeException exception) {
                log.warn("Failed to advance Telegram wizard custom time step in chat {}",
                        chatId, exception);
                deleteForceReplyBestEffort(chatId, newForceReplyMessageId, sender);
                return;
            }

            boolean applied;
            synchronized (draft) {
                applied = drafts.get(key) == draft
                        && draft.step == Step.WAITING_TIME_CUSTOM
                        && draft.version == version;
                if (applied) {
                    draft.time = customTime;
                    draft.forceReplyMessageId = newForceReplyMessageId;
                    draft.step = Step.WAITING_LOCATION;
                    draft.lastActivityAt = clock.instant();
                    draft.version++;
                }
            }
            if (applied) {
                deleteForceReplyBestEffort(chatId, oldForceReplyMessageId, sender);
            } else {
                deleteForceReplyBestEffort(chatId, newForceReplyMessageId, sender);
            }
            return;
        }

        if (step == Step.WAITING_LOCATION) {
            if (normalized.isBlank()) {
                retryWithForceReply(
                        key, draft, version, Step.WAITING_LOCATION, chatId,
                        oldForceReplyMessageId, msg("wizard.invalid_location"), sender);
                return;
            }

            Integer newForceReplyMessageId = null;
            try {
                newForceReplyMessageId = sender.sendForceReply(
                        chatId, msg("wizard.max_players.force_reply"), sourceMessageId);
                sender.editMessageText(
                        chatId, messageId, msg("wizard.max_players.prompt"), null);
            } catch (RuntimeException exception) {
                log.warn("Failed to advance Telegram wizard location step in chat {}",
                        chatId, exception);
                deleteForceReplyBestEffort(chatId, newForceReplyMessageId, sender);
                return;
            }

            boolean applied;
            synchronized (draft) {
                applied = drafts.get(key) == draft
                        && draft.step == Step.WAITING_LOCATION
                        && draft.version == version;
                if (applied) {
                    draft.location = normalized;
                    draft.forceReplyMessageId = newForceReplyMessageId;
                    draft.step = Step.WAITING_MAX_PLAYERS;
                    draft.lastActivityAt = clock.instant();
                    draft.version++;
                }
            }
            if (applied) {
                deleteForceReplyBestEffort(chatId, oldForceReplyMessageId, sender);
            } else {
                deleteForceReplyBestEffort(chatId, newForceReplyMessageId, sender);
            }
            return;
        }

        if (step != Step.WAITING_MAX_PLAYERS) {
            return;
        }

        Integer maxPlayers;
        try {
            maxPlayers = Integer.parseInt(normalized);
        } catch (NumberFormatException exception) {
            maxPlayers = null;
        }
        if (maxPlayers == null || maxPlayers <= 0) {
            retryWithForceReply(
                    key, draft, version, Step.WAITING_MAX_PLAYERS, chatId,
                    oldForceReplyMessageId, msg("wizard.invalid_max_players"), sender);
            return;
        }

        try {
            sender.editMessageText(
                    chatId,
                    messageId,
                    msg("wizard.confirm.prompt", date, time, location, maxPlayers),
                    confirmKeyboard());
        } catch (RuntimeException exception) {
            log.warn("Failed to show Telegram wizard confirmation in chat {}", chatId, exception);
            return;
        }

        Integer forceReplyToDelete = null;
        boolean applied;
        synchronized (draft) {
            applied = drafts.get(key) == draft
                    && draft.step == Step.WAITING_MAX_PLAYERS
                    && draft.version == version;
            if (applied) {
                draft.maxPlayers = maxPlayers;
                draft.step = Step.CONFIRM;
                draft.forceReplyMessageId = null;
                draft.lastActivityAt = clock.instant();
                draft.version++;
                forceReplyToDelete = oldForceReplyMessageId;
            }
        }
        if (applied) {
            deleteForceReplyBestEffort(chatId, forceReplyToDelete, sender);
        }
    }

    public void cancel(long userId, long chatId, TelegramMessageSender sender) {
        var key = new DraftKey(chatId, userId);
        var draft = drafts.get(key);
        if (draft == null) {
            sendBestEffort(chatId, msg("wizard.not_active"), sender);
            return;
        }

        boolean confirming;
        boolean removed = false;
        synchronized (draft) {
            confirming = draft.confirming.get();
            if (!confirming) {
                removed = drafts.remove(key, draft);
            }
        }
        if (confirming) {
            sendBestEffort(chatId, msg("wizard.confirm_in_progress"), sender);
            return;
        }
        if (removed) {
            cleanupDraft(draft, sender);
        }
    }

    public void cancelSilently(long userId, long chatId, TelegramMessageSender sender) {
        var key = new DraftKey(chatId, userId);
        var draft = drafts.get(key);
        if (draft == null) {
            return;
        }
        boolean removed = false;
        synchronized (draft) {
            if (!draft.confirming.get()) {
                removed = drafts.remove(key, draft);
            }
        }
        if (removed) {
            cleanupDraft(draft, sender);
        }
    }

    public void expireDrafts(TelegramMessageSender senderOrNull) {
        var now = clock.instant();
        for (var entry : drafts.entrySet()) {
            var key = entry.getKey();
            var draft = entry.getValue();
            boolean removed = false;
            synchronized (draft) {
                if (draft.confirming.get()) {
                    continue;
                }
                if (draft.lastActivityAt != null
                        && draft.lastActivityAt.plus(DRAFT_TTL).isBefore(now)) {
                    removed = drafts.remove(key, draft);
                }
            }
            if (removed && senderOrNull != null) {
                try {
                    cleanupDraft(draft, senderOrNull);
                } catch (RuntimeException exception) {
                    log.warn("Failed to clean up expired Telegram wizard draft for chat {}",
                            key.chatId(), exception);
                }
            }
        }
    }

    private void handleConfirm(DraftKey key, long chatId, Draft draft, TelegramMessageSender sender) {
        LocalDate date;
        LocalTime time;
        String location;
        Integer maxPlayers;
        int messageId;
        long targetChatId;
        synchronized (draft) {
            if (drafts.get(key) != draft || !canConfirm(draft)) {
                return;
            }
            if (!draft.confirming.compareAndSet(false, true)) {
                return;
            }
            date = draft.date;
            time = draft.time;
            location = draft.location;
            maxPlayers = draft.maxPlayers;
            messageId = draft.messageId;
            targetChatId = draft.chatId;
            draft.version++;
        }

        Match match;
        try {
            match = matchService.create(new CreateMatchCommand(
                    LocalDateTime.of(date, time), location, maxPlayers));
        } catch (RuntimeException exception) {
            log.error("Failed to create match from Telegram wizard for chat {}", chatId, exception);
            try {
                restoreErrorUi(chatId, messageId, draft, sender);
            } catch (RuntimeException uiException) {
                log.warn("Failed to restore Telegram wizard error UI in chat {}",
                        chatId, uiException);
            } finally {
                deleteForceReplyBestEffort(chatId, takeForceReplyMessageId(draft), sender);
                synchronized (draft) {
                    draft.confirming.set(false);
                    draft.lastActivityAt = clock.instant();
                }
            }
            return;
        }

        try {
            matchChatService.record(match.id(), targetChatId);
        } catch (RuntimeException exception) {
            log.warn("Failed to record Telegram chat {} for match {}",
                    targetChatId, match.id(), exception);
        }

        try {
            notificationService.sendPoll(match.id(), targetChatId, sender);
        } catch (RuntimeException exception) {
            log.warn("Failed to send Telegram attendance poll for match {} in chat {}",
                    match.id(), targetChatId, exception);
        }

        try {
            try {
                sender.editMessageText(
                        chatId, messageId, msg("create_match.success", match.id()), null);
            } catch (RuntimeException exception) {
                log.warn("Failed to edit Telegram wizard success message in chat {}", chatId, exception);
                try {
                    sender.sendMessage(chatId, msg("create_match.success", match.id()), null);
                    try {
                        sender.deleteMessage(chatId, messageId);
                    } catch (RuntimeException deleteException) {
                        log.warn("Failed to delete stale Telegram wizard confirmation message {} in chat {}",
                                messageId, chatId, deleteException);
                    }
                } catch (RuntimeException sendException) {
                    log.error("Failed to send Telegram wizard success message in chat {}",
                            chatId, sendException);
                }
            }
            deleteForceReplyBestEffort(chatId, takeForceReplyMessageId(draft), sender);
        } finally {
            if (!drafts.remove(key, draft)) {
                log.warn("Telegram wizard draft for chat {} was already removed or replaced", chatId);
            }
        }
    }

    private void restoreErrorUi(
            long chatId,
            int messageId,
            Draft draft,
            TelegramMessageSender sender) {
        var keyboard = confirmKeyboard();
        try {
            sender.editMessageText(chatId, messageId, msg("wizard.error"), keyboard);
        } catch (RuntimeException editException) {
            log.warn("Failed to edit Telegram wizard error message in chat {}", chatId, editException);
            try {
                var newMessageId = sender.sendMessage(chatId, msg("wizard.error"), keyboard);
                synchronized (draft) {
                    draft.messageId = newMessageId;
                    draft.version++;
                    draft.lastActivityAt = clock.instant();
                }
                try {
                    sender.deleteMessage(chatId, messageId);
                } catch (RuntimeException deleteException) {
                    log.warn("Failed to delete Telegram wizard old error message {} in chat {}",
                            messageId, chatId, deleteException);
                }
            } catch (RuntimeException sendException) {
                log.warn("Failed to send Telegram wizard error message in chat {}", chatId, sendException);
            }
        }
    }

    private Draft getActiveDraft(DraftKey key, long chatId, TelegramMessageSender sender) {
        var draft = drafts.get(key);
        if (draft == null) {
            return null;
        }
        long draftChatId;
        boolean removed = false;
        synchronized (draft) {
            draftChatId = draft.chatId;
            if (draftChatId == chatId && !draft.confirming.get() && isExpiredLocked(draft)) {
                removed = drafts.remove(key, draft);
            }
        }
        if (draftChatId != chatId) {
            return null;
        }
        if (removed) {
            cleanupDraft(draft, sender);
            return null;
        }
        return draft;
    }

    private boolean isExpiredLocked(Draft draft) {
        return draft.lastActivityAt != null
                && draft.lastActivityAt.plus(DRAFT_TTL).isBefore(clock.instant());
    }

    private boolean isAllowedDate(LocalDate date) {
        var today = LocalDate.now(clock);
        return !date.isBefore(today) && !date.isAfter(today.plusDays(ALLOWED_DAYS_AHEAD));
    }

    private boolean isAllowedTime(LocalDate date, LocalTime time) {
        if (!PRESET_TIMES.contains(time)) {
            return false;
        }
        if (date.equals(LocalDate.now(clock))) {
            return time.isAfter(LocalTime.now(clock));
        }
        return true;
    }

    private boolean isPastCustomTime(LocalDate date, LocalTime time) {
        if (date == null || !date.equals(LocalDate.now(clock))) {
            return false;
        }
        var now = LocalTime.now(clock).truncatedTo(ChronoUnit.MINUTES);
        return !time.isAfter(now);
    }

    private List<String> allowedTimeOptions(LocalDate date) {
        return TIME_OPTIONS.stream()
                .filter(option -> isAllowedTime(date, LocalTime.parse(option)))
                .toList();
    }

    private boolean hasAllowedTimes(LocalDate date) {
        return !allowedTimeOptions(date).isEmpty();
    }

    private static LocalTime parseCustomTime(String text) {
        var matcher = CUSTOM_TIME_PATTERN.matcher(text);
        if (!matcher.matches()) {
            return null;
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            return null;
        }
        return LocalTime.of(hour, minute);
    }

    private static boolean canConfirm(Draft draft) {
        return draft.step == Step.CONFIRM
                && draft.date != null
                && draft.time != null
                && draft.location != null
                && !draft.location.isBlank()
                && draft.maxPlayers != null
                && draft.maxPlayers > 0;
    }

    private boolean isCurrent(DraftKey key, Draft draft, long version) {
        synchronized (draft) {
            return drafts.get(key) == draft && draft.version == version;
        }
    }

    private void retryWithForceReply(
            DraftKey key,
            Draft draft,
            long version,
            Step expectedStep,
            long chatId,
            Integer oldForceReplyMessageId,
            String text,
            TelegramMessageSender sender) {
        Integer sourceMessageId;
        synchronized (draft) {
            sourceMessageId = draft.sourceMessageId;
        }
        int newForceReplyMessageId;
        try {
            newForceReplyMessageId = sender.sendForceReply(chatId, text, sourceMessageId);
        } catch (RuntimeException exception) {
            log.warn("Failed to send Telegram wizard validation reply in chat {}", chatId, exception);
            return;
        }

        boolean applied;
        synchronized (draft) {
            applied = drafts.get(key) == draft
                    && draft.step == expectedStep
                    && draft.version == version;
            if (applied) {
                draft.forceReplyMessageId = newForceReplyMessageId;
                draft.lastActivityAt = clock.instant();
                draft.version++;
            }
        }
        if (applied) {
            deleteForceReplyBestEffort(chatId, oldForceReplyMessageId, sender);
        } else {
            deleteForceReplyBestEffort(chatId, newForceReplyMessageId, sender);
        }
    }

    private Integer takeForceReplyMessageId(Draft draft) {
        synchronized (draft) {
            var forceReplyMessageId = draft.forceReplyMessageId;
            draft.forceReplyMessageId = null;
            return forceReplyMessageId;
        }
    }

    private void sendBestEffort(long chatId, String text, TelegramMessageSender sender) {
        try {
            sender.sendMessage(chatId, text, null);
        } catch (RuntimeException exception) {
            log.warn("Failed to send Telegram wizard message to chat {}", chatId, exception);
        }
    }

    private void deleteForceReplyBestEffort(
            long chatId, Integer forceReplyMessageId, TelegramMessageSender sender) {
        if (forceReplyMessageId == null) {
            return;
        }
        try {
            sender.deleteMessage(chatId, forceReplyMessageId);
        } catch (RuntimeException exception) {
            log.warn("Failed to delete Telegram wizard force-reply message {} in chat {}",
                    forceReplyMessageId, chatId, exception);
        }
    }

    private String cleanupMessageKey(Draft draft) {
        synchronized (draft) {
            return isExpiredLocked(draft) ? "wizard.expired" : "wizard.cancelled";
        }
    }

    private void cleanupDraft(Draft draft, TelegramMessageSender sender) {
        if (draft == null) {
            return;
        }
        long chatId;
        int messageId;
        Integer forceReplyMessageId;
        synchronized (draft) {
            chatId = draft.chatId;
            messageId = draft.messageId;
            forceReplyMessageId = draft.forceReplyMessageId;
        }
        var messageKey = cleanupMessageKey(draft);

        try {
            sender.editMessageText(chatId, messageId, msg(messageKey), null);
        } catch (RuntimeException exception) {
            log.warn("Failed to edit Telegram wizard cleanup message {} in chat {}",
                    messageId, chatId, exception);
        }
        deleteForceReplyBestEffort(chatId, forceReplyMessageId, sender);
    }

    private String msg(String key, Object... args) {
        return messages.getMessage(key, args, TelegramLocale.TELEGRAM_LOCALE);
    }

    private InlineKeyboardMarkup dateKeyboard() {
        var rows = new ArrayList<InlineKeyboardRow>();
        var row = new InlineKeyboardRow();
        var today = LocalDate.now(clock);
        for (var offset = 0; offset < 7; offset++) {
            var date = today.plusDays(offset);
            row.add(InlineKeyboardButton.builder()
                    .text(date.format(DATE_BUTTON_FORMATTER))
                    .callbackData("wizard:date:" + date)
                    .build());
            if (row.size() == 2) {
                rows.add(row);
                row = new InlineKeyboardRow();
            }
        }
        if (!row.isEmpty()) {
            rows.add(row);
        }
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }

    private InlineKeyboardMarkup timeKeyboard(LocalDate date) {
        var rows = new ArrayList<InlineKeyboardRow>();
        var row = new InlineKeyboardRow();
        for (var time : allowedTimeOptions(date)) {
            row.add(InlineKeyboardButton.builder()
                    .text(time)
                    .callbackData("wizard:time:" + time)
                    .build());
            if (row.size() == 2) {
                rows.add(row);
                row = new InlineKeyboardRow();
            }
        }
        if (!row.isEmpty()) {
            rows.add(row);
        }
        var otherRow = new InlineKeyboardRow();
        otherRow.add(InlineKeyboardButton.builder()
                .text(msg("wizard.time.other"))
                .callbackData("wizard:time-other")
                .build());
        rows.add(otherRow);
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }

    private InlineKeyboardMarkup confirmKeyboard() {
        var row = new InlineKeyboardRow();
        row.add(InlineKeyboardButton.builder()
                .text(msg("wizard.confirm.create"))
                .callbackData("wizard:confirm")
                .build());
        row.add(InlineKeyboardButton.builder()
                .text(msg("wizard.confirm.cancel"))
                .callbackData("wizard:cancel")
                .build());
        return InlineKeyboardMarkup.builder().keyboard(List.of(row)).build();
    }

    record DraftKey(long chatId, long userId) {
    }

    private enum Step {
        WAITING_DATE,
        WAITING_TIME,
        WAITING_TIME_CUSTOM,
        WAITING_LOCATION,
        WAITING_MAX_PLAYERS,
        CONFIRM
    }

    private static class Draft {
        long chatId;
        Integer sourceMessageId;
        int messageId;
        Integer forceReplyMessageId;
        Step step;
        LocalDate date;
        LocalTime time;
        String location;
        Integer maxPlayers;
        Instant lastActivityAt;
        long version;
        final AtomicBoolean confirming = new AtomicBoolean(false);
    }
}
