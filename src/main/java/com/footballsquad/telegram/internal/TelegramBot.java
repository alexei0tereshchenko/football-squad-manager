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
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Component
@ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = false)
public class TelegramBot implements SpringLongPollingBot, LongPollingUpdateConsumer {

    private static final Logger log = LoggerFactory.getLogger(TelegramBot.class);

    private final TelegramCommandHandler commandHandler;
    private final TelegramAuthorization authorization;
    private final MessageSource messages;
    private final String botToken;
    private final String botUsername;
    private final Locale locale = Locale.forLanguageTag("ru");

    private volatile TelegramClient telegramClient;

    @Autowired
    public TelegramBot(
            TelegramCommandHandler commandHandler,
            TelegramAuthorization authorization,
            @Qualifier("telegramMessageSource") MessageSource messages,
            @Value("${telegram.bot.token:}") String botToken,
            @Value("${telegram.bot.username:}") String botUsername) {
        this.commandHandler = Objects.requireNonNull(commandHandler, "commandHandler must not be null");
        this.authorization = Objects.requireNonNull(authorization, "authorization must not be null");
        this.messages = Objects.requireNonNull(messages, "messages must not be null");
        this.botToken = botToken;
        this.botUsername = botUsername;
        validateCredentials();
        if (!authorization.isRestricted()) {
            log.warn("Telegram bot is enabled with no allowed-chat-ids or allowed-user-ids configured; "
                    + "any chat/user can execute commands.");
        }
    }

    private void validateCredentials() {
        if (botToken == null || botToken.isBlank() || botUsername == null || botUsername.isBlank()) {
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
        try {
            handleUpdate(update);
        } catch (Exception ex) {
            log.error("Failed to process Telegram update", ex);
            sendInternalErrorReply(update);
        }
    }

    private void handleUpdate(Update update) {
        if (update == null || !update.hasMessage() || update.getMessage() == null) {
            return;
        }
        var message = update.getMessage();
        if (!message.hasText() || message.getChatId() == null) {
            return;
        }

        var chatId = message.getChatId();
        var userId = message.getFrom() != null ? message.getFrom().getId() : null;
        if (!authorization.isAllowed(chatId, userId)) {
            log.info("Ignoring Telegram command from unauthorized chat {} (user {})", chatId, userId);
            return;
        }

        var text = message.getText();
        commandHandler.handle(text, chatId).ifPresent(reply -> {
            try {
                sendMessage(chatId, reply);
            } catch (Exception exception) {
                log.error("Failed to send Telegram reply to chat {}", chatId, exception);
            }
        });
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
            sendMessage(message.getChatId(), messages.getMessage("telegram.internal_error", null, locale));
        } catch (Exception exception) {
            log.error("Failed to send Telegram internal error reply", exception);
        }
    }

    protected void sendMessage(long chatId, String text) throws TelegramApiException {
        execute(new SendMessage(String.valueOf(chatId), text));
    }

    protected void execute(SendMessage message) throws TelegramApiException {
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
