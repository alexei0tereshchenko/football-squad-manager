package com.footballsquad.telegram.internal;

import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.MatchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ForceReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class TelegramWizard {

    private static final Logger log = LoggerFactory.getLogger(TelegramWizard.class);
    private static final Locale LOCALE = Locale.forLanguageTag("ru");
    private static final Duration DRAFT_TTL = Duration.ofMinutes(30);
    private static final DateTimeFormatter DATE_BUTTON_FORMATTER = DateTimeFormatter.ofPattern("dd.MM");
    private static final List<String> TIME_OPTIONS = List.of("18:00", "19:00", "20:00", "21:00", "22:00");

    private final MatchService matchService;
    private final MessageSource messages;
    // In-memory wizard drafts keyed by (chatId, userId), with a 30-minute TTL.
    // Updates to a single draft are synchronized; confirmation is atomic to prevent duplicate matches.
    private final Map<DraftKey, Draft> drafts = new ConcurrentHashMap<>();

    public TelegramWizard(
            MatchService matchService,
            @Qualifier("telegramMessageSource") MessageSource messages) {
        this.matchService = Objects.requireNonNull(matchService, "matchService must not be null");
        this.messages = Objects.requireNonNull(messages, "messages must not be null");
    }

    public void start(long userId, long chatId, TelegramMessageSender sender) {
        var key = new DraftKey(chatId, userId);
        var previous = drafts.remove(key);
        if (previous != null) {
            cleanupDraft(previous, sender);
        }

        var draft = new Draft();
        draft.chatId = chatId;
        draft.step = Step.WAITING_DATE;
        draft.lastActivityAt = Instant.now();
        draft.messageId = sender.sendMessage(chatId, msg("wizard.date.prompt"), dateKeyboard());
        drafts.put(key, draft);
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
            synchronized (draft) {
                if (drafts.get(key) != draft || draft.step != Step.WAITING_DATE) {
                    return;
                }
                LocalDate date;
                try {
                    date = LocalDate.parse(data.substring("wizard:date:".length()));
                } catch (DateTimeParseException exception) {
                    log.debug("Ignoring malformed wizard date callback: {}", data);
                    return;
                }
                draft.date = date;
                draft.step = Step.WAITING_TIME;
                draft.lastActivityAt = Instant.now();
                version = ++draft.version;
                messageId = draft.messageId;
            }
            if (!isCurrent(key, draft, version)) {
                return;
            }
            sender.editMessageText(chatId, messageId, msg("wizard.time.prompt"), timeKeyboard());
            return;
        }

        if (data.startsWith("wizard:time:")) {
            int messageId;
            long version;
            synchronized (draft) {
                if (drafts.get(key) != draft || draft.step != Step.WAITING_TIME || draft.date == null) {
                    return;
                }
                LocalTime time;
                try {
                    time = LocalTime.parse(data.substring("wizard:time:".length()));
                } catch (DateTimeParseException exception) {
                    log.debug("Ignoring malformed wizard time callback: {}", data);
                    return;
                }
                draft.time = time;
                draft.step = Step.WAITING_LOCATION;
                draft.lastActivityAt = Instant.now();
                version = ++draft.version;
                messageId = draft.messageId;
            }
            if (!isCurrent(key, draft, version)) {
                return;
            }
            sender.editMessageText(chatId, messageId, msg("wizard.location.prompt"), null);
            if (!isCurrent(key, draft, version)) {
                return;
            }
            var forceReplyMessageId = sender.sendMessage(
                    chatId, msg("wizard.location.force_reply"), forceReplyKeyboard());
            applyForceReplyIfCurrent(key, draft, version, chatId, forceReplyMessageId, sender);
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
        boolean locationStep;
        boolean invalid;
        Integer oldForceReplyMessageId;
        int messageId = 0;
        long version;
        LocalDate confirmDate = null;
        LocalTime confirmTime = null;
        String confirmLocation = null;
        Integer confirmMaxPlayers = null;

        synchronized (draft) {
            if (drafts.get(key) != draft) {
                return;
            }
            if (draft.step == Step.WAITING_LOCATION) {
                locationStep = true;
                if (normalized.isBlank()) {
                    invalid = true;
                    oldForceReplyMessageId = draft.forceReplyMessageId;
                    draft.forceReplyMessageId = null;
                    draft.lastActivityAt = Instant.now();
                    version = ++draft.version;
                } else {
                    invalid = false;
                    draft.location = normalized;
                    oldForceReplyMessageId = draft.forceReplyMessageId;
                    draft.forceReplyMessageId = null;
                    draft.step = Step.WAITING_MAX_PLAYERS;
                    draft.lastActivityAt = Instant.now();
                    version = ++draft.version;
                    messageId = draft.messageId;
                }
            } else if (draft.step == Step.WAITING_MAX_PLAYERS) {
                locationStep = false;
                Integer maxPlayers;
                try {
                    maxPlayers = Integer.parseInt(normalized);
                } catch (NumberFormatException exception) {
                    maxPlayers = null;
                }
                if (maxPlayers == null || maxPlayers <= 0) {
                    invalid = true;
                    oldForceReplyMessageId = draft.forceReplyMessageId;
                    draft.forceReplyMessageId = null;
                    draft.lastActivityAt = Instant.now();
                    version = ++draft.version;
                } else {
                    invalid = false;
                    draft.maxPlayers = maxPlayers;
                    oldForceReplyMessageId = draft.forceReplyMessageId;
                    draft.forceReplyMessageId = null;
                    draft.step = Step.CONFIRM;
                    draft.lastActivityAt = Instant.now();
                    version = ++draft.version;
                    messageId = draft.messageId;
                    confirmDate = draft.date;
                    confirmTime = draft.time;
                    confirmLocation = draft.location;
                    confirmMaxPlayers = maxPlayers;
                }
            } else {
                return;
            }
        }

        deleteForceReplyBestEffort(chatId, oldForceReplyMessageId, sender);
        if (!isCurrent(key, draft, version)) {
            return;
        }

        if (locationStep) {
            if (invalid) {
                sendForceReplyIfCurrent(
                        key, draft, version, chatId, msg("wizard.invalid_location"), sender);
            } else {
                sender.editMessageText(
                        chatId, messageId, msg("wizard.max_players.prompt"), null);
                sendForceReplyIfCurrent(
                        key, draft, version, chatId, msg("wizard.max_players.force_reply"), sender);
            }
        } else if (invalid) {
            sendForceReplyIfCurrent(
                    key, draft, version, chatId, msg("wizard.invalid_max_players"), sender);
        } else {
            sender.editMessageText(
                    chatId,
                    messageId,
                    msg("wizard.confirm.prompt", confirmDate, confirmTime, confirmLocation, confirmMaxPlayers),
                    confirmKeyboard());
        }
    }

    public void cancel(long userId, long chatId, TelegramMessageSender sender) {
        var key = new DraftKey(chatId, userId);
        var draft = drafts.remove(key);
        if (draft == null) {
            try {
                sender.sendMessage(chatId, msg("wizard.not_active"), null);
            } catch (RuntimeException exception) {
                log.warn("Failed to send Telegram wizard not-active message to chat {}", chatId, exception);
            }
            return;
        }

        cleanupDraft(draft, sender);
    }

    private void handleConfirm(DraftKey key, long chatId, Draft draft, TelegramMessageSender sender) {
        LocalDate date;
        LocalTime time;
        String location;
        Integer maxPlayers;
        int messageId;
        long version;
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
            version = ++draft.version;
        }

        try {
            var match = matchService.create(new CreateMatchCommand(
                    LocalDateTime.of(date, time), location, maxPlayers));
            try {
                sender.editMessageText(
                        chatId, messageId, msg("create_match.success", match.id()), null);
            } catch (RuntimeException exception) {
                log.warn("Failed to edit Telegram wizard success message in chat {}", chatId, exception);
            }
            deleteForceReplyBestEffort(chatId, takeForceReplyMessageId(draft), sender);
            drafts.remove(key, draft);
        } catch (RuntimeException exception) {
            log.error("Failed to create match from Telegram wizard for chat {}", chatId, exception);
            try {
                try {
                    sender.editMessageText(chatId, messageId, msg("wizard.error"), null);
                } catch (RuntimeException editException) {
                    log.warn("Failed to edit Telegram wizard error message in chat {}", chatId, editException);
                }
                deleteForceReplyBestEffort(chatId, takeForceReplyMessageId(draft), sender);
            } finally {
                draft.confirming.set(false);
            }
        }
    }

    private Draft getActiveDraft(DraftKey key, long chatId, TelegramMessageSender sender) {
        var draft = drafts.get(key);
        if (draft == null) {
            return null;
        }
        long draftChatId;
        synchronized (draft) {
            draftChatId = draft.chatId;
        }
        if (draftChatId != chatId) {
            return null;
        }
        if (isExpired(draft)) {
            if (drafts.remove(key, draft)) {
                cleanupDraft(draft, sender);
            }
            return null;
        }
        return draft;
    }

    private static boolean isExpired(Draft draft) {
        synchronized (draft) {
            return draft.lastActivityAt != null
                    && draft.lastActivityAt.plus(DRAFT_TTL).isBefore(Instant.now());
        }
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

    private void applyForceReplyIfCurrent(
            DraftKey key,
            Draft draft,
            long version,
            long chatId,
            Integer forceReplyMessageId,
            TelegramMessageSender sender) {
        boolean applied;
        synchronized (draft) {
            applied = drafts.get(key) == draft && draft.version == version;
            if (applied) {
                draft.forceReplyMessageId = forceReplyMessageId;
            }
        }
        if (!applied) {
            deleteForceReplyBestEffort(chatId, forceReplyMessageId, sender);
        }
    }

    private void sendForceReplyIfCurrent(
            DraftKey key,
            Draft draft,
            long version,
            long chatId,
            String text,
            TelegramMessageSender sender) {
        if (!isCurrent(key, draft, version)) {
            return;
        }
        var forceReplyMessageId = sender.sendMessage(chatId, text, forceReplyKeyboard());
        boolean applied;
        synchronized (draft) {
            applied = drafts.get(key) == draft && draft.version == version;
            if (applied) {
                draft.forceReplyMessageId = forceReplyMessageId;
            }
        }
        if (!applied) {
            deleteForceReplyBestEffort(chatId, forceReplyMessageId, sender);
        }
    }

    private Integer takeForceReplyMessageId(Draft draft) {
        synchronized (draft) {
            var forceReplyMessageId = draft.forceReplyMessageId;
            draft.forceReplyMessageId = null;
            return forceReplyMessageId;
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

        try {
            sender.editMessageText(chatId, messageId, msg("wizard.cancelled"), null);
        } catch (RuntimeException exception) {
            log.warn("Failed to edit Telegram wizard cancellation message {} in chat {}",
                    messageId, chatId, exception);
        }
        deleteForceReplyBestEffort(chatId, forceReplyMessageId, sender);
    }

    private String msg(String key, Object... args) {
        return messages.getMessage(key, args, LOCALE);
    }

    private InlineKeyboardMarkup dateKeyboard() {
        var rows = new ArrayList<InlineKeyboardRow>();
        var row = new InlineKeyboardRow();
        var today = LocalDate.now();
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

    private InlineKeyboardMarkup timeKeyboard() {
        var rows = new ArrayList<InlineKeyboardRow>();
        var row = new InlineKeyboardRow();
        for (var time : TIME_OPTIONS) {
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

    private static ForceReplyKeyboard forceReplyKeyboard() {
        return ForceReplyKeyboard.builder().selective(true).build();
    }

    record DraftKey(long chatId, long userId) {
    }

    private enum Step {
        WAITING_DATE,
        WAITING_TIME,
        WAITING_LOCATION,
        WAITING_MAX_PLAYERS,
        CONFIRM
    }

    private static class Draft {
        long chatId;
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
