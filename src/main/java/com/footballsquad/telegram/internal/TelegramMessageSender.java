package com.footballsquad.telegram.internal;

import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;

public interface TelegramMessageSender {

    int sendMessage(long chatId, String text, ReplyKeyboard replyMarkup);

    int sendForceReply(long chatId, String text, Integer replyToMessageId);

    void editMessageText(long chatId, int messageId, String text, InlineKeyboardMarkup replyMarkup);

    void deleteMessage(long chatId, int messageId);

    void answerCallbackQuery(String callbackQueryId, String text);
}
