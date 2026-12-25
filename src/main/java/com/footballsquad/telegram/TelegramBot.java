package com.footballsquad.telegram;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.longpolling.starter.SpringLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.List;
import java.util.Objects;

@Component
@ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = true)
public class TelegramBot implements SpringLongPollingBot, LongPollingUpdateConsumer {

    private static final Logger log = LoggerFactory.getLogger(TelegramBot.class);

    private final TelegramCommandHandler commandHandler;

    @Value("${telegram.bot.token}")
    private String botToken;

    @Value("${telegram.bot.username}")
    private String botUsername;

    private volatile TelegramClient telegramClient;

    public TelegramBot(TelegramCommandHandler commandHandler) {
        this.commandHandler = Objects.requireNonNull(commandHandler, "commandHandler must not be null");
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
        if (update == null || !update.hasMessage() || update.getMessage() == null) {
            return;
        }
        var message = update.getMessage();
        if (!message.hasText() || message.getChatId() == null) {
            return;
        }

        var text = message.getText();
        var chatId = message.getChatId();
        commandHandler.handle(text, chatId).ifPresent(reply -> {
            try {
                execute(new SendMessage(chatId.toString(), reply));
            } catch (Exception exception) {
                log.error("Failed to send Telegram reply to chat {}", chatId, exception);
            }
        });
    }

    private void execute(SendMessage message) throws TelegramApiException {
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
