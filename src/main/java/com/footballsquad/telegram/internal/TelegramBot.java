package com.footballsquad.telegram.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.longpolling.starter.SpringLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.DeleteMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ForceReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = false)
public class TelegramBot implements SpringLongPollingBot, LongPollingUpdateConsumer, TelegramMessageSender {

    private static final Logger log = LoggerFactory.getLogger(TelegramBot.class);

    private final TelegramCommandHandler commandHandler;
    private final TelegramAuthorization authorization;
    private final TelegramWizard wizard;
    private final TelegramMatchNotificationService notificationService;
    private final MessageSource messages;
    private final String botToken;
    private final String botUsername;

    private volatile TelegramClient telegramClient;

    @Autowired
    public TelegramBot(
            TelegramCommandHandler commandHandler,
            TelegramAuthorization authorization,
            TelegramWizard wizard,
            TelegramMatchNotificationService notificationService,
            @Qualifier("telegramMessageSource") MessageSource messages,
            @Value("${telegram.bot.token:}") String botToken,
            @Value("${telegram.bot.username:}") String botUsername) {
        this.commandHandler = Objects.requireNonNull(commandHandler, "commandHandler must not be null");
        this.authorization = Objects.requireNonNull(authorization, "authorization must not be null");
        this.wizard = Objects.requireNonNull(wizard, "wizard must not be null");
        this.notificationService = Objects.requireNonNull(
                notificationService, "notificationService must not be null");
        this.messages = Objects.requireNonNull(messages, "messages must not be null");
        this.botToken = botToken;
        this.botUsername = TelegramCommandParser.normalizeBotUsername(botUsername);
        validateCredentials();
    }

    private void validateCredentials() {
        if (botToken == null || botToken.isBlank() || botUsername.isBlank()) {
            throw new IllegalStateException(
                    "Telegram bot is enabled but telegram.bot.token or telegram.bot.username is empty. "
                            + "Set TELEGRAM_BOT_KEY and TELEGRAM_BOT_USERNAME env vars or disable the bot with "
                            + "TELEGRAM_BOT_ENABLED=false.");
        }
    }

    public String getBotUsername() {
        return botUsername;
    }

    @Override
    public String getBotToken() {
        return botToken;
    }

    @Override
    public LongPollingUpdateConsumer getUpdatesConsumer() {
        return this;
    }

    @Override
    public void consume(List<Update> updates) {
        if (updates == null) {
            return;
        }
        updates.forEach(this::onUpdateReceived);
    }

    public void onUpdateReceived(Update update) {
        if (update == null) {
            return;
        }
        if (update.hasCallbackQuery()) {
            handleCallbackQuery(update);
            return;
        }
        if (!update.hasMessage() || update.getMessage() == null) {
            return;
        }
        var message = update.getMessage();
        if (!message.hasText() || message.getChatId() == null) {
            return;
        }

        var chatId = message.getChatId();
        var userId = message.getFrom() != null ? message.getFrom().getId() : null;
        if (userId == null) {
            log.debug("Ignoring Telegram message without user in chat {}", chatId);
            return;
        }
        if (!authorization.isAllowed(chatId, userId)) {
            log.info("Ignoring Telegram command from unauthorized chat {} (user {})", chatId, userId);
            return;
        }

        try {
            var text = message.getText();
            var parsed = TelegramCommandParser.parse(text, botUsername);
            if (parsed.isPresent()) {
                var command = parsed.get();
                var name = command.name();
                if ("/cancel".equals(name)) {
                    wizard.cancel(userId, chatId, this);
                    return;
                }
                boolean isFlowStartingCommand = "/start".equals(name) || "/create_match".equals(name);
                if (isFlowStartingCommand) {
                    wizard.cancelSilently(userId, chatId, this);
                    if ("/create_match".equals(name) && command.args().isBlank()) {
                        wizard.start(userId, chatId, message.getMessageId(), this);
                    } else {
                        delegateToCommandHandler(text, chatId, userId);
                    }
                    return;
                }
                delegateToCommandHandler(text, chatId, userId);
                return;
            }
            if (text.startsWith("/")) {
                return;
            }
            wizard.handleText(userId, chatId, text, this);
        } catch (Exception ex) {
            log.error("Failed to process Telegram update", ex);
            if (authorization.isAllowed(chatId, userId)) {
                sendInternalErrorReply(update);
            }
        }
    }

    private void delegateToCommandHandler(String text, long chatId, long userId) {
        commandHandler.handle(text, chatId, userId).ifPresent(reply -> {
            try {
                sendMessage(chatId, reply);
            } catch (Exception exception) {
                log.error("Failed to send Telegram reply to chat {}", chatId, exception);
            }
        });
    }

    private void handleCallbackQuery(Update update) {
        var callbackQuery = update.getCallbackQuery();
        if (callbackQuery == null) {
            return;
        }
        var callbackQueryId = callbackQuery.getId();
        if (callbackQuery.getMessage() == null || callbackQuery.getMessage().getChatId() == null) {
            log.warn("Ignoring Telegram callback query {} without message/chat", callbackQueryId);
            answerCallbackQuery(callbackQueryId, null);
            return;
        }
        var chatId = callbackQuery.getMessage().getChatId();
        var userId = callbackQuery.getFrom() != null ? callbackQuery.getFrom().getId() : null;
        if (userId == null) {
            log.debug("Ignoring Telegram callback query {} without user", callbackQueryId);
            answerCallbackQuery(callbackQueryId, null);
            return;
        }
        if (!authorization.isAllowed(chatId, userId)) {
            log.info("Ignoring Telegram callback from unauthorized chat {} (user {})", chatId, userId);
            answerCallbackQuery(callbackQueryId, null);
            return;
        }

        String answerText = null;
        var data = callbackQuery.getData();
        boolean isAttendanceVote = data != null && data.startsWith("attendance:vote:");
        try {
            if (isAttendanceVote) {
                answerText = handleAttendanceVoteCallback(userId, chatId, data);
            } else if (data != null && data.startsWith("wizard:")) {
                wizard.handleCallback(userId, chatId, data, this);
            } else {
                log.debug("Ignoring unsupported Telegram callback data: {}", data);
            }
        } catch (Exception ex) {
            log.error("Failed to process Telegram callback query", ex);
            if (isAttendanceVote) {
                answerText = messages.getMessage(
                        "telegram.internal_error", null, TelegramLocale.TELEGRAM_LOCALE);
            } else if (authorization.isAllowed(chatId, userId)) {
                try {
                    sendMessage(
                            chatId,
                            messages.getMessage(
                                    "telegram.internal_error", null, TelegramLocale.TELEGRAM_LOCALE),
                            null);
                } catch (RuntimeException sendException) {
                    log.error("Failed to send Telegram internal error reply", sendException);
                }
            }
        } finally {
            answerCallbackQuery(callbackQueryId, answerText);
        }
    }

    private String handleAttendanceVoteCallback(long userId, long chatId, String data) {
        var parts = data.split(":", 4);
        if (parts.length != 4) {
            log.warn("Ignoring malformed attendance vote callback data: {}", data);
            return messages.getMessage(
                    "poll.vote_failed", null, TelegramLocale.TELEGRAM_LOCALE);
        }
        UUID matchId;
        try {
            matchId = UUID.fromString(parts[2]);
        } catch (IllegalArgumentException exception) {
            log.warn("Ignoring attendance vote callback with invalid match id: {}", data);
            return messages.getMessage(
                    "poll.vote_failed", null, TelegramLocale.TELEGRAM_LOCALE);
        }
        return notificationService.handleVoteCallback(userId, chatId, matchId, parts[3]);
    }

    private void sendInternalErrorReply(Update update) {
        try {
            if (update == null || !update.hasMessage() || update.getMessage() == null) {
                return;
            }
            var message = update.getMessage();
            if (!message.hasText() || message.getChatId() == null) {
                return;
            }
            sendMessage(message.getChatId(),
                    messages.getMessage("telegram.internal_error", null, TelegramLocale.TELEGRAM_LOCALE));
        } catch (Exception exception) {
            log.error("Failed to send Telegram internal error reply", exception);
        }
    }

    @Override
    public int sendMessage(long chatId, String text, ReplyKeyboard replyMarkup) {
        try {
            var sendMessage = new SendMessage(String.valueOf(chatId), text);
            if (replyMarkup != null) {
                sendMessage.setReplyMarkup(replyMarkup);
            }
            return execute(sendMessage).getMessageId();
        } catch (TelegramApiException exception) {
            throw new RuntimeException("Failed to send Telegram message", exception);
        }
    }

    @Override
    public int sendForceReply(long chatId, String text, Integer replyToMessageId) {
        try {
            var sendMessage = new SendMessage(String.valueOf(chatId), text);
            sendMessage.setReplyMarkup(
                    ForceReplyKeyboard.builder().forceReply(true).selective(true).build());
            if (replyToMessageId != null) {
                sendMessage.setReplyToMessageId(replyToMessageId);
            }
            return execute(sendMessage).getMessageId();
        } catch (TelegramApiException exception) {
            throw new RuntimeException("Failed to send Telegram force reply", exception);
        }
    }

    @Override
    public void editMessageText(long chatId, int messageId, String text, InlineKeyboardMarkup replyMarkup) {
        try {
            var editMessageText = EditMessageText.builder()
                    .chatId(String.valueOf(chatId))
                    .messageId(messageId)
                    .text(text)
                    .replyMarkup(replyMarkup)
                    .build();
            execute(editMessageText);
        } catch (TelegramApiException exception) {
            throw new RuntimeException("Failed to edit Telegram message", exception);
        }
    }

    @Override
    public void deleteMessage(long chatId, int messageId) {
        try {
            execute(new DeleteMessage(String.valueOf(chatId), messageId));
        } catch (Exception exception) {
            log.warn("Failed to delete Telegram message {} in chat {}", messageId, chatId, exception);
        }
    }

    @Override
    public void answerCallbackQuery(String callbackQueryId, String text) {
        try {
            var builder = AnswerCallbackQuery.builder().callbackQueryId(callbackQueryId);
            if (text != null) {
                builder.text(text);
            }
            execute(builder.build());
        } catch (Exception exception) {
            log.warn("Failed to answer Telegram callback query {}", callbackQueryId, exception);
        }
    }

    protected void sendMessage(long chatId, String text) throws TelegramApiException {
        execute(new SendMessage(String.valueOf(chatId), text));
    }

    protected Message execute(SendMessage message) throws TelegramApiException {
        return getTelegramClient().execute(message);
    }

    protected void execute(EditMessageText message) throws TelegramApiException {
        getTelegramClient().execute(message);
    }

    protected void execute(DeleteMessage message) throws TelegramApiException {
        getTelegramClient().execute(message);
    }

    protected void execute(AnswerCallbackQuery message) throws TelegramApiException {
        getTelegramClient().execute(message);
    }

    private TelegramClient getTelegramClient() {
        var client = telegramClient;
        if (client == null) {
            synchronized (this) {
                client = telegramClient;
                if (client == null) {
                    client = new OkHttpTelegramClient(botToken);
                    telegramClient = client;
                }
            }
        }
        return client;
    }
}
