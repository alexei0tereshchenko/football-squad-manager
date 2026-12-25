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

@Service
public class TelegramWizard {

    private static final Logger log = LoggerFactory.getLogger(TelegramWizard.class);
    private static final Locale LOCALE = Locale.forLanguageTag("ru");
    private static final Duration DRAFT_TTL = Duration.ofMinutes(30);
    private static final DateTimeFormatter DATE_BUTTON_FORMATTER = DateTimeFormatter.ofPattern("dd.MM");
    private static final List<String> TIME_OPTIONS = List.of("18:00", "19:00", "20:00", "21:00", "22:00");

    private final MatchService matchService;
    private final MessageSource messages;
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
            if (draft.step != Step.WAITING_DATE) {
                return;
            }
            try {
                var date = LocalDate.parse(data.substring("wizard:date:".length()));
                draft.date = date;
                draft.step = Step.WAITING_TIME;
                draft.lastActivityAt = Instant.now();
                sender.editMessageText(chatId, draft.messageId, msg("wizard.time.prompt"), timeKeyboard());
            } catch (DateTimeParseException exception) {
                log.debug("Ignoring malformed wizard date callback: {}", data);
            }
            return;
        }
        if (data.startsWith("wizard:time:")) {
            if (draft.step != Step.WAITING_TIME || draft.date == null) {
                return;
            }
            try {
                var time = LocalTime.parse(data.substring("wizard:time:".length()));
                draft.time = time;
                draft.step = Step.WAITING_LOCATION;
                draft.lastActivityAt = Instant.now();
                sender.editMessageText(chatId, draft.messageId, msg("wizard.location.prompt"), null);
                draft.forceReplyMessageId = sender.sendMessage(
                        chatId, msg("wizard.location.force_reply"), forceReplyKeyboard());
            } catch (DateTimeParseException exception) {
                log.debug("Ignoring malformed wizard time callback: {}", data);
            }
            return;
        }
        if ("wizard:confirm".equals(data)) {
            if (!canConfirm(draft)) {
                return;
            }
            try {
                var match = matchService.create(new CreateMatchCommand(
                        LocalDateTime.of(draft.date, draft.time), draft.location, draft.maxPlayers));
                draft.lastActivityAt = Instant.now();
                sender.editMessageText(chatId, draft.messageId, msg("create_match.success", match.id()), null);
                deleteForceReply(draft, chatId, sender);
                drafts.remove(key, draft);
            } catch (RuntimeException exception) {
                log.error("Failed to create match from Telegram wizard for chat {}", chatId, exception);
                draft.lastActivityAt = Instant.now();
                sender.editMessageText(chatId, draft.messageId, msg("wizard.error"), null);
                deleteForceReply(draft, chatId, sender);
                drafts.remove(key, draft);
            }
            return;
        }
        if ("wizard:cancel".equals(data)) {
            cancel(userId, chatId, sender);
        }
    }

    public void handleText(long userId, long chatId, String text, TelegramMessageSender sender) {
        var key = new DraftKey(chatId, userId);
        var draft = getActiveDraft(key, chatId, sender);
        if (draft == null || (draft.step != Step.WAITING_LOCATION && draft.step != Step.WAITING_MAX_PLAYERS)) {
            return;
        }

        var normalized = text == null ? "" : text.trim();
        if (draft.step == Step.WAITING_LOCATION) {
            if (normalized.isBlank()) {
                replaceForceReply(draft, chatId, msg("wizard.invalid_location"), sender);
                return;
            }
            draft.location = normalized;
            deleteForceReply(draft, chatId, sender);
            draft.step = Step.WAITING_MAX_PLAYERS;
            draft.lastActivityAt = Instant.now();
            sender.editMessageText(chatId, draft.messageId, msg("wizard.max_players.prompt"), null);
            draft.forceReplyMessageId = sender.sendMessage(
                    chatId, msg("wizard.max_players.force_reply"), forceReplyKeyboard());
            return;
        }

        Integer maxPlayers;
        try {
            maxPlayers = Integer.parseInt(normalized);
        } catch (NumberFormatException exception) {
            maxPlayers = null;
        }
        if (maxPlayers == null || maxPlayers <= 0) {
            replaceForceReply(draft, chatId, msg("wizard.invalid_max_players"), sender);
            return;
        }
        draft.maxPlayers = maxPlayers;
        deleteForceReply(draft, chatId, sender);
        draft.step = Step.CONFIRM;
        draft.lastActivityAt = Instant.now();
        sender.editMessageText(
                chatId,
                draft.messageId,
                msg("wizard.confirm.prompt", draft.date, draft.time, draft.location, draft.maxPlayers),
                confirmKeyboard());
    }

    public void cancel(long userId, long chatId, TelegramMessageSender sender) {
        var key = new DraftKey(chatId, userId);
        var draft = getActiveDraft(key, chatId, sender);
        if (draft == null) {
            sender.sendMessage(chatId, msg("wizard.not_active"), null);
            return;
        }

        draft.lastActivityAt = Instant.now();
        cleanupDraft(draft, sender);
        drafts.remove(key, draft);
    }

    private Draft getActiveDraft(DraftKey key, long chatId, TelegramMessageSender sender) {
        var draft = drafts.get(key);
        if (draft == null || draft.chatId != chatId) {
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
        return draft.lastActivityAt != null
                && draft.lastActivityAt.plus(DRAFT_TTL).isBefore(Instant.now());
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

    private void cleanupDraft(Draft draft, TelegramMessageSender sender) {
        sender.editMessageText(draft.chatId, draft.messageId, msg("wizard.cancelled"), null);
        deleteForceReply(draft, draft.chatId, sender);
    }

    private void replaceForceReply(Draft draft, long chatId, String text, TelegramMessageSender sender) {
        deleteForceReply(draft, chatId, sender);
        draft.forceReplyMessageId = sender.sendMessage(chatId, text, forceReplyKeyboard());
    }

    private void deleteForceReply(Draft draft, long chatId, TelegramMessageSender sender) {
        if (draft.forceReplyMessageId != null) {
            sender.deleteMessage(chatId, draft.forceReplyMessageId);
            draft.forceReplyMessageId = null;
        }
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
    }
}
