package com.footballsquad.telegram;

import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import com.footballsquad.telegram.internal.TelegramWizard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ForceReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TelegramWizardTest {

    private static final long USER_ID = 42L;
    private static final long CHAT_ID = -100123L;
    private static final int PROMPT_MESSAGE_ID = 10;
    private static final int LOCATION_FORCE_REPLY_ID = 11;
    private static final int MAX_PLAYERS_FORCE_REPLY_ID = 12;
    private static final Locale LOCALE = Locale.forLanguageTag("ru");
    private static final LocalTime TIME = LocalTime.of(20, 0);

    @Mock
    TelegramMessageSender sender;

    @Mock
    MatchService matchService;

    private final ResourceBundleMessageSource messages = TestTelegramMessages.newMessageSource();

    private TelegramWizard wizard;

    @BeforeEach
    void setUp() {
        wizard = new TelegramWizard(matchService, messages);
    }

    @Test
    void shouldStartWizardAndSendDateKeyboard() {
        stubMessageIds();
        var today = LocalDate.now();

        wizard.start(USER_ID, CHAT_ID, sender);

        var markupCaptor = ArgumentCaptor.forClass(ReplyKeyboard.class);
        verify(sender).sendMessage(eq(CHAT_ID), eq(msg("wizard.date.prompt")), markupCaptor.capture());
        assertThat(markupCaptor.getValue()).isInstanceOf(InlineKeyboardMarkup.class);
        var keyboard = (InlineKeyboardMarkup) markupCaptor.getValue();
        var buttons = buttons(keyboard);
        assertThat(buttons).hasSize(7);
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactlyElementsOf(IntStream.rangeClosed(0, 6)
                        .mapToObj(offset -> "wizard:date:" + today.plusDays(offset))
                        .toList());
        assertThat(keyboard.getKeyboard()).extracting(List::size).containsExactly(2, 2, 2, 1);
    }

    @Test
    void shouldShowTimeKeyboardAfterDateCallback() {
        stubMessageIds();
        var today = LocalDate.now();
        wizard.start(USER_ID, CHAT_ID, sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + today, sender);

        var markupCaptor = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.time.prompt")), markupCaptor.capture());
        var buttons = buttons(markupCaptor.getValue());
        assertThat(buttons).hasSize(5);
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly(
                        "wizard:time:18:00",
                        "wizard:time:19:00",
                        "wizard:time:20:00",
                        "wizard:time:21:00",
                        "wizard:time:22:00");
    }

    @Test
    void shouldAskForLocationWithForceReplyAfterTimeCallback() {
        stubMessageIds();
        advanceToTimeStep();

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:20:00", sender);

        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        var markupCaptor = ArgumentCaptor.forClass(ReplyKeyboard.class);
        verify(sender).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.location.force_reply")), markupCaptor.capture());
        assertThat(markupCaptor.getValue()).isInstanceOf(ForceReplyKeyboard.class);
        assertThat(((ForceReplyKeyboard) markupCaptor.getValue()).getSelective()).isTrue();
    }

    @Test
    void shouldAcceptLocationAndAskForMaxPlayers() {
        stubMessageIds();
        advanceToLocationStep();

        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);

        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.max_players.prompt")), isNull());
        var markupCaptor = ArgumentCaptor.forClass(ReplyKeyboard.class);
        verify(sender).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.max_players.force_reply")), markupCaptor.capture());
        assertThat(markupCaptor.getValue()).isInstanceOf(ForceReplyKeyboard.class);
    }

    @Test
    void shouldAcceptMaxPlayersAndShowConfirmation() {
        stubMessageIds();
        var today = advanceToMaxPlayersStep();

        wizard.handleText(USER_ID, CHAT_ID, "10", sender);

        verify(sender).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        var expectedPrompt = msg("wizard.confirm.prompt", today, TIME, "Поле 1", 10);
        var markupCaptor = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(expectedPrompt), markupCaptor.capture());
        assertThat(expectedPrompt)
                .contains(today.toString())
                .contains("20:00")
                .contains("Поле 1")
                .contains("10");
        var buttons = buttons(markupCaptor.getValue());
        assertThat(buttons).hasSize(2);
        assertThat(buttons).extracting(InlineKeyboardButton::getText)
                .containsExactly(msg("wizard.confirm.create"), msg("wizard.confirm.cancel"));
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly("wizard:confirm", "wizard:cancel");
        assertThat(markupCaptor.getValue().getKeyboard()).extracting(List::size).containsExactly(2);
    }

    @Test
    void shouldCreateMatchOnConfirmCallback() {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(
                        matchId, LocalDateTime.of(today, TIME), "Поле 1", 10, MatchStatus.SCHEDULED, null));

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        verify(matchService).create(new CreateMatchCommand(
                LocalDateTime.of(today, TIME), "Поле 1", 10));
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("create_match.success", matchId)),
                isNull());
        verify(sender).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        clearInvocations(sender);
        wizard.handleText(USER_ID, CHAT_ID, "ignored", sender);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldShowErrorAndRemoveDraftWhenMatchCreationFails() {
        stubMessageIds();
        advanceToConfirmStep();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenThrow(new IllegalArgumentException("failed"));

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.error")), isNull());
        clearInvocations(sender);
        wizard.handleText(USER_ID, CHAT_ID, "ignored", sender);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldCancelWizardAndRemoveDraft() {
        stubMessageIds();
        advanceToLocationStep();

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:cancel", sender);

        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.cancelled")), isNull());
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        clearInvocations(sender);
        wizard.handleText(USER_ID, CHAT_ID, "ignored", sender);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldRejectBlankLocationAndStayOnLocationStep() {
        stubMessageIds();
        advanceToLocationStep();

        wizard.handleText(USER_ID, CHAT_ID, "   ", sender);

        var markupCaptor = ArgumentCaptor.forClass(ReplyKeyboard.class);
        verify(sender).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.invalid_location")), markupCaptor.capture());
        assertThat(markupCaptor.getValue()).isInstanceOf(ForceReplyKeyboard.class);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.max_players.prompt")), isNull());

        wizard.handleText(USER_ID, CHAT_ID, "Поле 2", sender);

        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.max_players.prompt")), isNull());
    }

    @Test
    void shouldRejectInvalidMaxPlayersAndStayOnMaxPlayersStep() {
        stubMessageIds();
        advanceToMaxPlayersStep();

        for (var invalid : List.of("abc", "0", "-1")) {
            wizard.handleText(USER_ID, CHAT_ID, invalid, sender);
        }

        var markupCaptor = ArgumentCaptor.forClass(ReplyKeyboard.class);
        verify(sender, times(3)).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.invalid_max_players")), markupCaptor.capture());
        assertThat(markupCaptor.getAllValues())
                .allSatisfy(markup -> assertThat(markup).isInstanceOf(ForceReplyKeyboard.class));
        verify(sender, never()).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                argThat(text -> text != null && text.startsWith("Создать матч")),
                isNull());
    }

    @Test
    void shouldIgnoreTextWithoutActiveDraft() {
        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);

        verifyNoInteractions(sender);
    }

    @Test
    void shouldIgnoreUnknownCallbackData() {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, sender);
        clearInvocations(sender);

        assertThatCode(() -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:unknown", sender))
                .doesNotThrowAnyException();
        verifyNoInteractions(sender);
    }

    private void stubMessageIds() {
        when(sender.sendMessage(eq(CHAT_ID), anyString(), any(ReplyKeyboard.class)))
                .thenReturn(
                        PROMPT_MESSAGE_ID,
                        LOCATION_FORCE_REPLY_ID,
                        MAX_PLAYERS_FORCE_REPLY_ID,
                        13,
                        14,
                        15,
                        16);
    }

    private LocalDate advanceToTimeStep() {
        var today = LocalDate.now();
        wizard.start(USER_ID, CHAT_ID, sender);
        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + today, sender);
        return today;
    }

    private LocalDate advanceToLocationStep() {
        var today = advanceToTimeStep();
        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:20:00", sender);
        return today;
    }

    private LocalDate advanceToMaxPlayersStep() {
        var today = advanceToLocationStep();
        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);
        return today;
    }

    private LocalDate advanceToConfirmStep() {
        var today = advanceToMaxPlayersStep();
        wizard.handleText(USER_ID, CHAT_ID, "10", sender);
        return today;
    }

    private String msg(String key, Object... args) {
        return messages.getMessage(key, args, LOCALE);
    }

    private static List<InlineKeyboardButton> buttons(InlineKeyboardMarkup keyboard) {
        return keyboard.getKeyboard().stream()
                .flatMap(row -> row.stream())
                .toList();
    }
}
