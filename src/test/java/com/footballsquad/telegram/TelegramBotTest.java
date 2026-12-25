package com.footballsquad.telegram;

import com.footballsquad.telegram.internal.TelegramAuthorization;
import com.footballsquad.telegram.internal.TelegramBot;
import com.footballsquad.telegram.internal.TelegramCommandHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.chat.Chat;
import org.telegram.telegrambots.meta.api.objects.message.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TelegramBotTest {

    @Mock
    TelegramCommandHandler commandHandler;

    @Test
    void onUpdateReceivedDoesNotThrowWhenCommandHandlerThrows() {
        when(commandHandler.handle("/start", 123L)).thenThrow(new RuntimeException("handler failed"));
        var bot = new CapturingTelegramBot(commandHandler);

        assertThatCode(() -> bot.onUpdateReceived(textUpdate("/start", 123L)))
                .doesNotThrowAnyException();

        assertThat(bot.sentMessages()).extracting(SendMessage::getChatId).containsExactly("123");
        assertThat(bot.sentMessages()).extracting(SendMessage::getText)
                .containsExactly("Произошла внутренняя ошибка. Попробуйте позже.");
    }

    @Test
    void onUpdateReceivedDoesNotThrowWhenSendingFails() {
        when(commandHandler.handle("/start", 123L)).thenReturn(Optional.of("welcome"));
        var bot = new CapturingTelegramBot(commandHandler);
        bot.failExecute(true);

        assertThatCode(() -> bot.onUpdateReceived(textUpdate("/start", 123L)))
                .doesNotThrowAnyException();
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedIgnoresNonTextUpdates() {
        var bot = new CapturingTelegramBot(commandHandler);

        bot.onUpdateReceived(callbackUpdate());
        bot.onUpdateReceived(messageWithoutTextUpdate());

        assertThat(bot.sentMessages()).isEmpty();
        verifyNoInteractions(commandHandler);
    }

    @Test
    void onUpdateReceivedRepliesWithLocalizedWelcomeToStart() {
        var welcome = TestTelegramMessages.newMessageSource()
                .getMessage("start.welcome", null, Locale.forLanguageTag("ru"));
        when(commandHandler.handle("/start", 123L)).thenReturn(Optional.of(welcome));
        var bot = new CapturingTelegramBot(commandHandler);

        bot.onUpdateReceived(textUpdate("/start", 123L));

        assertThat(welcome).contains("Добро пожаловать");
        assertThat(bot.sentMessages()).hasSize(1);
        assertThat(bot.sentMessages().get(0).getChatId()).isEqualTo("123");
        assertThat(bot.sentMessages().get(0).getText()).isEqualTo(welcome);
    }

    @Test
    void consumeIsolatesPerUpdateFailures() {
        when(commandHandler.handle("/first", 123L)).thenThrow(new RuntimeException("handler failed"));
        when(commandHandler.handle("/second", 123L)).thenReturn(Optional.of("second reply"));
        var bot = new CapturingTelegramBot(commandHandler);

        bot.consume(List.of(textUpdate("/first", 123L), textUpdate("/second", 123L)));

        assertThat(bot.sentMessages()).extracting(SendMessage::getText)
                .containsExactly("Произошла внутренняя ошибка. Попробуйте позже.", "second reply");
    }

    @Test
    void onUpdateReceivedIgnoresUnauthorizedChatWithoutReplying() {
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("123", ""));

        bot.onUpdateReceived(textUpdate("/start", 999L));

        verifyNoInteractions(commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedDoesNotReplyWhenUnauthorizedHandlerWouldThrow() {
        lenient().when(commandHandler.handle("/start", 999L)).thenThrow(new RuntimeException("handler failed"));
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("123", ""));

        assertThatCode(() -> bot.onUpdateReceived(textUpdate("/start", 999L)))
                .doesNotThrowAnyException();

        verify(commandHandler, never()).handle("/start", 999L);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedProcessesAllowedChat() {
        when(commandHandler.handle("/start", 123L)).thenReturn(Optional.of("reply"));
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("123", ""));

        bot.onUpdateReceived(textUpdate("/start", 123L));

        verify(commandHandler).handle("/start", 123L);
        assertThat(bot.sentMessages()).hasSize(1);
    }

    @Test
    void onUpdateReceivedProcessesAllowedUser() {
        when(commandHandler.handle("/start", 999L)).thenReturn(Optional.of("reply"));
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("", "42"));

        bot.onUpdateReceived(textUpdate("/start", 999L, 42L));

        verify(commandHandler).handle("/start", 999L);
        assertThat(bot.sentMessages()).hasSize(1);
    }

    @Test
    void shouldRejectBlankTokenWhenEnabled() {
        assertThatThrownBy(() -> new TelegramBot(
                commandHandler, allowAll(), TestTelegramMessages.newMessageSource(), "", "test_bot"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("token")
                .hasMessageContaining("username");
    }

    @Test
    void shouldRejectBlankUsernameWhenEnabled() {
        assertThatThrownBy(() -> new TelegramBot(
                commandHandler, allowAll(), TestTelegramMessages.newMessageSource(), "test-token", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("token")
                .hasMessageContaining("username");
    }

    @Test
    void shouldRejectBlankTokenAndUsernameWhenEnabled() {
        assertThatThrownBy(() -> new TelegramBot(
                commandHandler, allowAll(), TestTelegramMessages.newMessageSource(), "", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("token")
                .hasMessageContaining("username");
    }

    private static TelegramAuthorization allowAll() {
        return new TelegramAuthorization("", "", true);
    }

    private static Update textUpdate(String text, long chatId) {
        return textUpdate(text, chatId, null);
    }

    private static Update textUpdate(String text, long chatId, Long userId) {
        var builder = Message.builder()
                .messageId(1)
                .chat(Chat.builder().id(chatId).type("private").build())
                .text(text);
        if (userId != null) {
            builder.from(User.builder().id(userId).isBot(false).firstName("Test").build());
        }
        var update = new Update();
        update.setUpdateId(1);
        update.setMessage(builder.build());
        return update;
    }

    private static Update callbackUpdate() {
        var update = new Update();
        update.setUpdateId(1);
        update.setCallbackQuery(new CallbackQuery());
        return update;
    }

    private static Update messageWithoutTextUpdate() {
        var message = Message.builder()
                .messageId(2)
                .chat(Chat.builder().id(123L).type("private").build())
                .build();
        var update = new Update();
        update.setUpdateId(2);
        update.setMessage(message);
        return update;
    }

    private static final class CapturingTelegramBot extends TelegramBot {

        private final List<SendMessage> sentMessages = new ArrayList<>();
        private boolean failExecute;

        private CapturingTelegramBot(TelegramCommandHandler commandHandler) {
            this(commandHandler, allowAll());
        }

        private CapturingTelegramBot(TelegramCommandHandler commandHandler, TelegramAuthorization authorization) {
            super(commandHandler, authorization, TestTelegramMessages.newMessageSource(), "test-token", "test_bot");
        }

        private void failExecute(boolean failExecute) {
            this.failExecute = failExecute;
        }

        private List<SendMessage> sentMessages() {
            return sentMessages;
        }

        @Override
        protected void execute(SendMessage message) {
            if (failExecute) {
                throw new RuntimeException("send failed");
            }
            sentMessages.add(message);
        }
    }
}
