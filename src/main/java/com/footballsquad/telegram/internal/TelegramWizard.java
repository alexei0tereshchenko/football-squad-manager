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
    private static final DateTimeFormatter DATE_BUTTON_FORMATTER = DateTimeFormatter.ofPattern("dd.MM");
    private static final List<String> TIME_OPTIONS = List.of("18:00", "19:00", "20:00", "21:00", "22:00");

    private final MatchService matchService;
    private final MessageSource messages;
    private final Map<Long, Draft> drafts = new ConcurrentHashMap<>();

    public TelegramWizard(
            MatchService matchService,
            @Qualifier("telegramMessageSource") MessageSource messages) {
        this.matchService = Objects.requireNonNull(matchService, "matchService must not be null");
        this.messages = Objects.requireNonNull(messages, "messages must not be null");
    }

    public void start(long userId, long chatId, TelegramMessageSender sender) {
        var draft = new Draft();
        draft.chatId = chatId;
        draft.step = Step.WAITING_DATE;
        draft.messageId = sender.sendMessage(chatId, msg("wizard.date.prompt"), dateKeyboard());
        drafts.put(userId, draft);
    }

    public void handleCallback(long userId, long chatId, String data, TelegramMessageSender sender) {
        if (data == null) {
            return;
        }
        var draft = drafts.get(userId);
        if (draft == null) {
            return;
        }

        if (data.startsWith("wizard:date:")) {
            try {
                var date = LocalDate.parse(data.substring("wizard:date:".length()));
                draft.date = date;
                draft.step = Step.WAITING_TIME;
                sender.editMessageText(chatId, draft.messageId, msg("wizard.time.prompt"), timeKeyboard());
            } catch (DateTimeParseException exception) {
                log.debug("Ignoring malformed wizard date callback: {}", data);
            }
            return;
        }
        if (data.startsWith("wizard:time:")) {
            try {
                var time = LocalTime.parse(data.substring("wizard:time:".length()));
                draft.time = time;
                draft.step = Step.WAITING_LOCATION;
                sender.editMessageText(chatId, draft.messageId, msg("wizard.location.prompt"), null);
                draft.forceReplyMessageId = sender.sendMessage(
                        chatId, msg("wizard.location.force_reply"), forceReplyKeyboard());
            } catch (DateTimeParseException exception) {
                log.debug("Ignoring malformed wizard time callback: {}", data);
            }
            return;
        }
        if ("wizard:confirm".equals(data)) {
            try {
                var match = matchService.create(new CreateMatchCommand(
                        LocalDateTime.of(draft.date, draft.time), draft.location, draft.maxPlayers));
                sender.editMessageText(chatId, draft.messageId, msg("create_match.success", match.id()), null);
                if (draft.forceReplyMessageId != null) {
                    sender.deleteMessage(chatId, draft.forceReplyMessageId);
                }
                drafts.remove(userId);
            } catch (RuntimeException exception) {
                log.error("Failed to create match from Telegram wizard for chat {}", chatId, exception);
                sender.editMessageText(chatId, draft.messageId, msg("wizard.error"), null);
                drafts.remove(userId);
            }
            return;
        }
        if ("wizard:cancel".equals(data)) {
            cancel(userId, chatId, sender);
        }
    }

    public void handleText(long userId, long chatId, String text, TelegramMessageSender sender) {
        var draft = drafts.get(userId);
        if (draft == null) {
            return;
        }

        var normalized = text == null ? "" : text.trim();
        if (draft.step == Step.WAITING_LOCATION) {
            if (normalized.isBlank()) {
                draft.forceReplyMessageId = sender.sendMessage(
                        chatId, msg("wizard.invalid_location"), forceReplyKeyboard());
                return;
            }
            draft.location = normalized;
            if (draft.forceReplyMessageId != null) {
                sender.deleteMessage(chatId, draft.forceReplyMessageId);
            }
            draft.step = Step.WAITING_MAX_PLAYERS;
            sender.editMessageText(chatId, draft.messageId, msg("wizard.max_players.prompt"), null);
            draft.forceReplyMessageId = sender.sendMessage(
                    chatId, msg("wizard.max_players.force_reply"), forceReplyKeyboard());
            return;
        }
        if (draft.step == Step.WAITING_MAX_PLAYERS) {
            Integer maxPlayers;
            try {
                maxPlayers = Integer.parseInt(normalized);
            } catch (NumberFormatException exception) {
                maxPlayers = null;
            }
            if (maxPlayers == null || maxPlayers <= 0) {
                draft.forceReplyMessageId = sender.sendMessage(
                        chatId, msg("wizard.invalid_max_players"), forceReplyKeyboard());
                return;
            }
            draft.maxPlayers = maxPlayers;
            if (draft.forceReplyMessageId != null) {
                sender.deleteMessage(chatId, draft.forceReplyMessageId);
                draft.forceReplyMessageId = null;
            }
            draft.step = Step.CONFIRM;
            sender.editMessageText(
                    chatId,
                    draft.messageId,
                    msg("wizard.confirm.prompt", draft.date, draft.time, draft.location, draft.maxPlayers),
                    confirmKeyboard());
        }
    }

    public void cancel(long userId, long chatId, TelegramMessageSender sender) {
        var draft = drafts.get(userId);
        if (draft == null) {
            return;
        }

        sender.editMessageText(chatId, draft.messageId, msg("wizard.cancelled"), null);
        if (draft.forceReplyMessageId != null) {
            sender.deleteMessage(chatId, draft.forceReplyMessageId);
        }
        drafts.remove(userId);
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
    }
}
