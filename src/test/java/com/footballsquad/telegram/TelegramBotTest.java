package com.footballsquad.telegram;

import com.footballsquad.telegram.internal.TelegramAuthorization;
import com.footballsquad.telegram.internal.TelegramBot;
import com.footballsquad.telegram.internal.TelegramCommandHandler;
import com.footballsquad.telegram.internal.TelegramMatchNotificationService;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import com.footballsquad.telegram.internal.TelegramWizard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.chat.Chat;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ForceReplyKeyboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TelegramBotTest {

    @Mock
    TelegramCommandHandler commandHandler;

    @Mock
    TelegramWizard wizard;

    @Mock
    TelegramMatchNotificationService notificationService;

    @Test
    void onUpdateReceivedDoesNotThrowWhenCommandHandlerThrows() {
        when(commandHandler.handle("/start", 123L, 42L)).thenThrow(new RuntimeException("handler failed"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        assertThatCode(() -> bot.onUpdateReceived(textUpdate("/start", 123L)))
                .doesNotThrowAnyException();

        assertThat(bot.sentMessages()).extracting(SendMessage::getChatId).containsExactly("123");
        assertThat(bot.sentMessages()).extracting(SendMessage::getText)
                .containsExactly("Произошла внутренняя ошибка. Попробуйте позже.");
    }

    @Test
    void onUpdateReceivedDoesNotThrowWhenSendingFails() {
        when(commandHandler.handle("/start", 123L, 42L)).thenReturn(Optional.of("welcome"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);
        bot.failExecute(true);

        assertThatCode(() -> bot.onUpdateReceived(textUpdate("/start", 123L)))
                .doesNotThrowAnyException();
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedIgnoresNonTextUpdates() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(messageWithoutTextUpdate());

        assertThat(bot.sentMessages()).isEmpty();
        verifyNoInteractions(commandHandler, wizard);
    }

    @Test
    void onUpdateReceivedHandlesCallbackQueryThroughWizard() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(callbackUpdate("cb-1", "wizard:date:2026-12-25", 123L, 42L));

        verify(wizard).handleCallback(42L, 123L, "wizard:date:2026-12-25", bot);
        verifyNoInteractions(notificationService);
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly((String) null);
        verifyNoInteractions(commandHandler);
    }

    @Test
    void onUpdateReceivedRoutesAttendanceVoteCallbackToNotificationService() {
        var matchId = UUID.randomUUID();
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(callbackUpdate(
                "cb-1", "attendance:vote:" + matchId + ":GOING", 123L, 42L));

        verify(notificationService).handleVoteCallback(
                42L, 123L, matchId, "GOING");
        verifyNoInteractions(wizard, commandHandler);
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly((String) null);
    }

    @Test
    void onUpdateReceivedAnswersAttendanceCallbackWithReturnedText() {
        var matchId = UUID.randomUUID();
        when(notificationService.handleVoteCallback(
                42L, 123L, matchId, "GOING")).thenReturn("not registered");
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(callbackUpdate(
                "cb-1", "attendance:vote:" + matchId + ":GOING", 123L, 42L));

        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly("not registered");
    }

    @Test
    void onUpdateReceivedAnswersAttendanceCallbackWhenNotificationServiceThrows() {
        var matchId = UUID.randomUUID();
        when(notificationService.handleVoteCallback(
                42L, 123L, matchId, "GOING")).thenThrow(new RuntimeException("vote failed"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        assertThatCode(() -> bot.onUpdateReceived(callbackUpdate(
                "cb-1", "attendance:vote:" + matchId + ":GOING", 123L, 42L)))
                .doesNotThrowAnyException();

        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).hasSize(1);
        assertThat(bot.answeredCallbackTexts().get(0)).isNotBlank();
    }

    @Test
    void onUpdateReceivedAnswersCallbackWhenWizardThrows() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);
        doThrow(new RuntimeException("wizard failed")).when(wizard)
                .handleCallback(42L, 123L, "wizard:confirm", bot);

        assertThatCode(() -> bot.onUpdateReceived(callbackUpdate("cb-1", "wizard:confirm", 123L, 42L)))
                .doesNotThrowAnyException();

        verify(wizard).handleCallback(42L, 123L, "wizard:confirm", bot);
        assertThat(bot.sentMessages()).extracting(SendMessage::getChatId).containsExactly("123");
        assertThat(bot.sentMessages()).extracting(SendMessage::getText)
                .containsExactly("Произошла внутренняя ошибка. Попробуйте позже.");
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly((String) null);
    }

    @Test
    void onUpdateReceivedRechecksAuthorizationBeforeSendingCallbackError() {
        var authorization = mock(TelegramAuthorization.class);
        when(authorization.isAllowed(123L, 42L)).thenReturn(true);
        var bot = new CapturingTelegramBot(commandHandler, authorization, wizard);
        doThrow(new RuntimeException("wizard failed")).when(wizard)
                .handleCallback(42L, 123L, "wizard:confirm", bot);

        assertThatCode(() -> bot.onUpdateReceived(callbackUpdate("cb-1", "wizard:confirm", 123L, 42L)))
                .doesNotThrowAnyException();

        verify(authorization, times(2)).isAllowed(123L, 42L);
        assertThat(bot.sentMessages()).extracting(SendMessage::getChatId).containsExactly("123");
        assertThat(bot.sentMessages()).extracting(SendMessage::getText)
                .containsExactly("Произошла внутренняя ошибка. Попробуйте позже.");
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
    }

    @Test
    void onUpdateReceivedSkipsCallbackErrorWhenAuthorizationRevoked() {
        var authorization = mock(TelegramAuthorization.class);
        when(authorization.isAllowed(123L, 42L)).thenReturn(true, false);
        var bot = new CapturingTelegramBot(commandHandler, authorization, wizard);
        doThrow(new RuntimeException("wizard failed")).when(wizard)
                .handleCallback(42L, 123L, "wizard:confirm", bot);

        assertThatCode(() -> bot.onUpdateReceived(callbackUpdate("cb-1", "wizard:confirm", 123L, 42L)))
                .doesNotThrowAnyException();

        verify(authorization, times(2)).isAllowed(123L, 42L);
        assertThat(bot.sentMessages()).isEmpty();
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly((String) null);
    }

    @Test
    void onUpdateReceivedAnswersCallbackWhenWizardThrowsCheckedException() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);
        doAnswer(invocation -> {
            throw new IOException("wizard failed");
        }).when(wizard).handleCallback(42L, 123L, "wizard:confirm", bot);

        assertThatCode(() -> bot.onUpdateReceived(callbackUpdate("cb-1", "wizard:confirm", 123L, 42L)))
                .doesNotThrowAnyException();

        verify(wizard).handleCallback(42L, 123L, "wizard:confirm", bot);
        assertThat(bot.sentMessages()).extracting(SendMessage::getText)
                .containsExactly("Произошла внутренняя ошибка. Попробуйте позже.");
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly((String) null);
    }

    @Test
    void onUpdateReceivedAnswersCallbackWhenWizardAndErrorSendFail() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);
        bot.failExecute(true);
        doThrow(new RuntimeException("wizard failed")).when(wizard)
                .handleCallback(42L, 123L, "wizard:confirm", bot);

        assertThatCode(() -> bot.onUpdateReceived(callbackUpdate("cb-1", "wizard:confirm", 123L, 42L)))
                .doesNotThrowAnyException();

        verify(wizard).handleCallback(42L, 123L, "wizard:confirm", bot);
        assertThat(bot.sentMessages()).isEmpty();
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly((String) null);
    }

    @Test
    void onUpdateReceivedIgnoresCreateMatchAddressedToAnotherBot() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/create_match@other_bot", 123L, 42L));

        verifyNoInteractions(wizard, commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedIgnoresCreateMatchWithArgumentsAddressedToAnotherBot() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate(
                "/create_match@other_bot 2026-12-31T20:00 \"Pitch 1\" 10", 123L, 42L));

        verifyNoInteractions(wizard, commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedAnswersCallbackWithoutMessageAndSkipsWizard() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);
        var callbackQuery = new CallbackQuery();
        callbackQuery.setId("cb-1");
        callbackQuery.setFrom(User.builder().id(42L).isBot(false).firstName("Test").build());
        callbackQuery.setData("wizard:date:2026-12-25");
        var update = new Update();
        update.setUpdateId(1);
        update.setCallbackQuery(callbackQuery);

        assertThatCode(() -> bot.onUpdateReceived(update)).doesNotThrowAnyException();

        verifyNoInteractions(wizard, commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly((String) null);
    }

    @Test
    void onUpdateReceivedAnswersCallbackWithoutUserAndSkipsWizard() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);
        var callbackQuery = new CallbackQuery();
        callbackQuery.setId("cb-1");
        callbackQuery.setMessage(Message.builder()
                .messageId(1)
                .chat(Chat.builder().id(123L).type("private").build())
                .text("wizard")
                .build());
        callbackQuery.setData("wizard:date:2026-12-25");
        var update = new Update();
        update.setUpdateId(1);
        update.setCallbackQuery(callbackQuery);

        assertThatCode(() -> bot.onUpdateReceived(update)).doesNotThrowAnyException();

        verifyNoInteractions(wizard, commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly((String) null);
    }

    @Test
    void onUpdateReceivedDoesNotCancelWizardOnUnknownCommand() {
        when(commandHandler.handle("/foo", 123L, 42L)).thenReturn(Optional.empty());
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/foo", 123L, 42L));

        verify(wizard, never()).cancelSilently(42L, 123L, bot);
        verify(wizard, never()).cancel(42L, 123L, bot);
        verify(wizard, never()).handleText(42L, 123L, "/foo", bot);
        verify(commandHandler).handle("/foo", 123L, 42L);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedIgnoresCancelAddressedToAnotherBot() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/cancel@other_bot", 123L, 42L));

        verifyNoInteractions(wizard, commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedRoutesCancelToWizard() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/cancel", 123L, 42L));

        verify(wizard).cancel(42L, 123L, bot);
        verify(wizard, never()).cancelSilently(42L, 123L, bot);
        verifyNoInteractions(commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedRoutesCancelAddressedToThisBotToWizard() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/cancel@test_bot", 123L, 42L));

        verify(wizard).cancel(42L, 123L, bot);
        verify(wizard, never()).cancelSilently(42L, 123L, bot);
        verifyNoInteractions(commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedIgnoresUnauthorizedCancel() {
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("123", ""), wizard);

        bot.onUpdateReceived(textUpdate("/cancel", 999L, 42L));

        verifyNoInteractions(wizard, commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedStartsWizardForCreateMatchAddressedToThisBot() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/create_match@TEST_BOT", 123L, 42L));

        verify(wizard).cancelSilently(42L, 123L, bot);
        verify(wizard).start(42L, 123L, 1, bot);
        verifyNoInteractions(commandHandler);
    }

    @Test
    void onUpdateReceivedCancelsActiveWizardBeforeOneShotCreateMatch() {
        var text = "/create_match 2026-12-31T20:00 \"Pitch 1\" 10";
        when(commandHandler.handle(text, 123L, 42L)).thenReturn(Optional.of("created"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate(text, 123L, 42L));

        verify(wizard).cancelSilently(42L, 123L, bot);
        verify(wizard, never()).start(42L, 123L, 1, bot);
        verify(wizard, never()).cancel(42L, 123L, bot);
        verify(commandHandler).handle(text, 123L, 42L);
        assertThat(bot.sentMessages()).extracting(SendMessage::getText).containsExactly("created");
    }

    @Test
    void onUpdateReceivedDelegatesCreateMatchWithArgumentsToCommandHandler() {
        var text = "/create_match 2026-12-31T20:00 \"Pitch 1\" 10";
        when(commandHandler.handle(text, 123L, 42L)).thenReturn(Optional.of("created"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate(text, 123L, 42L));

        verify(wizard).cancelSilently(42L, 123L, bot);
        verify(wizard, never()).start(42L, 123L, 1, bot);
        verify(commandHandler).handle(text, 123L, 42L);
        assertThat(bot.sentMessages()).extracting(SendMessage::getText).containsExactly("created");
    }

    @Test
    void onUpdateReceivedCancelsActiveWizardBeforeStartCommand() {
        when(commandHandler.handle("/start", 123L, 42L)).thenReturn(Optional.of("welcome"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/start", 123L, 42L));

        verify(wizard).cancelSilently(42L, 123L, bot);
        verify(commandHandler).handle("/start", 123L, 42L);
        assertThat(bot.sentMessages()).extracting(SendMessage::getText).containsExactly("welcome");
    }

    @Test
    void onUpdateReceivedDelegatesCreateMatchWithArgumentsAndThisBotSuffixToCommandHandler() {
        var text = "/create_match@test_bot 2026-12-31T20:00 \"Pitch 1\" 10";
        when(commandHandler.handle(text, 123L, 42L)).thenReturn(Optional.of("created"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate(text, 123L, 42L));

        verify(wizard).cancelSilently(42L, 123L, bot);
        verify(wizard, never()).start(42L, 123L, 1, bot);
        verify(commandHandler).handle(text, 123L, 42L);
        assertThat(bot.sentMessages()).extracting(SendMessage::getText).containsExactly("created");
    }

    @Test
    void onUpdateReceivedStartsWizardForCreateMatchWithoutArguments() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/create_match", 123L, 42L));

        verify(wizard).cancelSilently(42L, 123L, bot);
        verify(wizard).start(42L, 123L, 1, bot);
        verifyNoInteractions(commandHandler);
    }

    @Test
    void onUpdateReceivedRoutesRegisterWithSuffixToCommandHandler() {
        var text = "/register@test_bot Ivan Petrov";
        when(commandHandler.handle(text, 123L, 42L)).thenReturn(Optional.of("registered"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate(text, 123L, 42L));

        verify(commandHandler).handle(text, 123L, 42L);
        verifyNoInteractions(wizard);
        assertThat(bot.sentMessages()).extracting(SendMessage::getText).containsExactly("registered");
    }

    @Test
    void onUpdateReceivedRoutesWhoamiToCommandHandler() {
        when(commandHandler.handle("/whoami", 123L, 42L)).thenReturn(Optional.of("whoami"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/whoami", 123L, 42L));

        verify(commandHandler).handle("/whoami", 123L, 42L);
        verifyNoInteractions(wizard);
        assertThat(bot.sentMessages()).extracting(SendMessage::getText).containsExactly("whoami");
    }

    @Test
    void onUpdateReceivedDelegatesNonCommandTextToWizard() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("Поле 1", 123L, 42L));

        verify(wizard).handleText(42L, 123L, "Поле 1", bot);
        verifyNoInteractions(commandHandler);
    }

    @Test
    void onUpdateReceivedIgnoresMessagesWithoutUser() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/start", 123L, null));
        bot.onUpdateReceived(textUpdate("/cancel", 123L, null));
        bot.onUpdateReceived(textUpdate("/create_match", 123L, null));
        bot.onUpdateReceived(textUpdate(
                "/create_match 2026-12-31T20:00 \"Pitch 1\" 10", 123L, null));
        bot.onUpdateReceived(textUpdate("Поле 1", 123L, null));

        verifyNoInteractions(commandHandler, wizard);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void sendForceReplyBuildsSelectiveForceReplyTargetingSourceMessage() {
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        var messageId = bot.sendForceReply(123L, "reply here", 42);

        assertThat(messageId).isEqualTo(1);
        assertThat(bot.sentMessages()).hasSize(1);
        var sent = bot.sentMessages().get(0);
        assertThat(sent.getChatId()).isEqualTo("123");
        assertThat(sent.getText()).isEqualTo("reply here");
        assertThat(sent.getReplyToMessageId()).isEqualTo(42);
        assertThat(sent.getReplyMarkup()).isInstanceOf(ForceReplyKeyboard.class);
        var markup = (ForceReplyKeyboard) sent.getReplyMarkup();
        assertThat(markup.getForceReply()).isTrue();
        assertThat(markup.getSelective()).isTrue();
    }

    @Test
    void onUpdateReceivedIgnoresUnauthorizedCallbackQuery() {
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("123", ""), wizard);

        bot.onUpdateReceived(callbackUpdate("cb-1", "wizard:date:2026-12-25", 999L, 42L));

        verifyNoInteractions(wizard, commandHandler);
        assertThat(bot.answeredCallbackIds()).containsExactly("cb-1");
        assertThat(bot.answeredCallbackTexts()).containsExactly((String) null);
    }

    @Test
    void onUpdateReceivedRepliesWithLocalizedWelcomeToStart() {
        var welcome = TestTelegramMessages.newMessageSource()
                .getMessage("start.welcome", null, Locale.forLanguageTag("ru"));
        when(commandHandler.handle("/start", 123L, 42L)).thenReturn(Optional.of(welcome));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.onUpdateReceived(textUpdate("/start", 123L));

        assertThat(welcome).contains("Добро пожаловать");
        assertThat(bot.sentMessages()).hasSize(1);
        assertThat(bot.sentMessages().get(0).getChatId()).isEqualTo("123");
        assertThat(bot.sentMessages().get(0).getText()).isEqualTo(welcome);
    }

    @Test
    void consumeIsolatesPerUpdateFailures() {
        when(commandHandler.handle("/first", 123L, 42L)).thenThrow(new RuntimeException("handler failed"));
        when(commandHandler.handle("/second", 123L, 42L)).thenReturn(Optional.of("second reply"));
        var bot = new CapturingTelegramBot(commandHandler, wizard);

        bot.consume(List.of(textUpdate("/first", 123L), textUpdate("/second", 123L)));

        assertThat(bot.sentMessages()).extracting(SendMessage::getText)
                .containsExactly("Произошла внутренняя ошибка. Попробуйте позже.", "second reply");
    }

    @Test
    void onUpdateReceivedIgnoresUnauthorizedChatWithoutReplying() {
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("123", ""), wizard);

        bot.onUpdateReceived(textUpdate("/start", 999L));

        verifyNoInteractions(commandHandler);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedDoesNotReplyWhenUnauthorizedHandlerWouldThrow() {
        lenient().when(commandHandler.handle("/start", 999L, 42L)).thenThrow(new RuntimeException("handler failed"));
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("123", ""), wizard);

        assertThatCode(() -> bot.onUpdateReceived(textUpdate("/start", 999L)))
                .doesNotThrowAnyException();

        verify(commandHandler, never()).handle("/start", 999L, 42L);
        assertThat(bot.sentMessages()).isEmpty();
    }

    @Test
    void onUpdateReceivedProcessesAllowedChat() {
        when(commandHandler.handle("/start", 123L, 42L)).thenReturn(Optional.of("reply"));
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("123", ""), wizard);

        bot.onUpdateReceived(textUpdate("/start", 123L));

        verify(commandHandler).handle("/start", 123L, 42L);
        assertThat(bot.sentMessages()).hasSize(1);
    }

    @Test
    void onUpdateReceivedProcessesAllowedUser() {
        when(commandHandler.handle("/start", 999L, 42L)).thenReturn(Optional.of("reply"));
        var bot = new CapturingTelegramBot(commandHandler, new TelegramAuthorization("", "42"), wizard);

        bot.onUpdateReceived(textUpdate("/start", 999L, 42L));

        verify(commandHandler).handle("/start", 999L, 42L);
        assertThat(bot.sentMessages()).hasSize(1);
    }

    @Test
    void shouldRejectBlankTokenWhenEnabled() {
        assertThatThrownBy(() -> new TelegramBot(
                commandHandler, allowAll(), wizard, notificationService,
                TestTelegramMessages.newMessageSource(), "", "test_bot"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("token")
                .hasMessageContaining("username");
    }

    @Test
    void shouldRejectBlankUsernameWhenEnabled() {
        assertThatThrownBy(() -> new TelegramBot(
                commandHandler, allowAll(), wizard, notificationService,
                TestTelegramMessages.newMessageSource(), "test-token", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("token")
                .hasMessageContaining("username");
    }

    @Test
    void shouldRejectBlankTokenAndUsernameWhenEnabled() {
        assertThatThrownBy(() -> new TelegramBot(
                commandHandler, allowAll(), wizard, notificationService,
                TestTelegramMessages.newMessageSource(), "", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("token")
                .hasMessageContaining("username");
    }

    private static TelegramAuthorization allowAll() {
        return new TelegramAuthorization("", "", true);
    }

    private static Update textUpdate(String text, long chatId) {
        return textUpdate(text, chatId, 42L);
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

    private static Update callbackUpdate(String callbackQueryId, String data, long chatId, long userId) {
        var callbackQuery = new CallbackQuery();
        callbackQuery.setId(callbackQueryId);
        callbackQuery.setFrom(User.builder().id(userId).isBot(false).firstName("Test").build());
        callbackQuery.setMessage(Message.builder()
                .messageId(1)
                .chat(Chat.builder().id(chatId).type("private").build())
                .text("wizard")
                .build());
        callbackQuery.setData(data);
        var update = new Update();
        update.setUpdateId(1);
        update.setCallbackQuery(callbackQuery);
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

    private final class CapturingTelegramBot extends TelegramBot {

        private final List<SendMessage> sentMessages = new ArrayList<>();
        private final List<String> answeredCallbackIds = new ArrayList<>();
        private final List<String> answeredCallbackTexts = new ArrayList<>();
        private boolean failExecute;

        private CapturingTelegramBot(TelegramCommandHandler commandHandler, TelegramWizard wizard) {
            this(commandHandler, allowAll(), wizard);
        }

        private CapturingTelegramBot(
                TelegramCommandHandler commandHandler,
                TelegramAuthorization authorization,
                TelegramWizard wizard) {
            super(commandHandler, authorization, wizard, notificationService,
                    TestTelegramMessages.newMessageSource(), "test-token", "test_bot");
        }

        private void failExecute(boolean failExecute) {
            this.failExecute = failExecute;
        }

        private List<SendMessage> sentMessages() {
            return sentMessages;
        }

        private List<String> answeredCallbackIds() {
            return answeredCallbackIds;
        }

        private List<String> answeredCallbackTexts() {
            return answeredCallbackTexts;
        }

        @Override
        protected Message execute(SendMessage message) {
            if (failExecute) {
                throw new RuntimeException("send failed");
            }
            sentMessages.add(message);
            return Message.builder()
                    .messageId(sentMessages.size())
                    .chat(Chat.builder().id(Long.parseLong(message.getChatId())).type("private").build())
                    .text(message.getText())
                    .build();
        }

        @Override
        protected void execute(AnswerCallbackQuery message) {
            answeredCallbackIds.add(message.getCallbackQueryId());
            answeredCallbackTexts.add(message.getText());
        }
    }
}
