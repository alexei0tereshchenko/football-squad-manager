package com.footballsquad.telegram;

import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.telegram.internal.TelegramMatchChatService;
import com.footballsquad.telegram.internal.TelegramMatchNotificationService;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import com.footballsquad.telegram.internal.TelegramWizard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TelegramWizardTest {

    private static final long USER_ID = 42L;
    private static final long CHAT_ID = -100123L;
    private static final int SOURCE_MESSAGE_ID = 42;
    private static final int PROMPT_MESSAGE_ID = 10;
    private static final int LOCATION_FORCE_REPLY_ID = 11;
    private static final int MAX_PLAYERS_FORCE_REPLY_ID = 12;
    private static final Locale LOCALE = Locale.forLanguageTag("ru");
    private static final LocalTime TIME = LocalTime.of(20, 0);
    private static final Instant INITIAL_INSTANT = Instant.parse("2026-12-26T19:30:00Z");
    private static final ZoneOffset ZONE = ZoneOffset.UTC;
    private static final LocalDate TODAY = INITIAL_INSTANT.atZone(ZONE).toLocalDate();

    @Mock
    TelegramMessageSender sender;

    @Mock
    MatchService matchService;

    @Mock
    TelegramMatchChatService matchChatService;

    @Mock
    TelegramMatchNotificationService notificationService;

    private final ResourceBundleMessageSource messages = TestTelegramMessages.newMessageSource();

    private MutableClock clock;
    private TelegramWizard wizard;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(INITIAL_INSTANT, ZONE);
        wizard = new TelegramWizard(
                matchService, matchChatService, notificationService, messages, clock);
    }

    @Test
    void shouldStartWizardAndSendDateKeyboard() {
        stubMessageIds();
        var today = TODAY;

        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);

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
    void shouldShowOnlyFuturePresetTimesForToday() {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + TODAY, sender);

        var markupCaptor = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.time.prompt")), markupCaptor.capture());
        var buttons = buttons(markupCaptor.getValue());
        assertThat(buttons).hasSize(4);
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly(
                        "wizard:time:20:00",
                        "wizard:time:21:00",
                        "wizard:time:22:00",
                        "wizard:time-other");
        assertThat(buttons.get(3).getText()).isEqualTo(msg("wizard.time.other"));
        assertThat(markupCaptor.getValue().getKeyboard()).extracting(List::size).containsExactly(2, 1, 1);
    }

    @Test
    void shouldShowAllPresetTimesForFutureDate() {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + TODAY.plusDays(1), sender);

        var markupCaptor = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.time.prompt")), markupCaptor.capture());
        var buttons = buttons(markupCaptor.getValue());
        assertThat(buttons).hasSize(6);
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly(
                        "wizard:time:18:00",
                        "wizard:time:19:00",
                        "wizard:time:20:00",
                        "wizard:time:21:00",
                        "wizard:time:22:00",
                        "wizard:time-other");
        assertThat(buttons.get(5).getText()).isEqualTo(msg("wizard.time.other"));
        assertThat(markupCaptor.getValue().getKeyboard()).extracting(List::size).containsExactly(2, 2, 1, 1);
    }

    @Test
    void shouldIgnorePastTimeCallbackForTodayAndAcceptFutureTime() throws Exception {
        stubMessageIds();
        advanceToTimeStep();
        var draft = activeDraft();
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:18:00", sender);

        verifyNoInteractions(sender);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME");
        assertThat(getDraftField(draft, "time")).isNull();

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:21:00", sender);

        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.location.force_reply"), SOURCE_MESSAGE_ID);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "time")).isEqualTo(LocalTime.of(21, 0));
    }

    @Test
    void shouldRejectCurrentTimeCallbackForToday() throws Exception {
        clock.setInstant(Instant.parse("2026-12-26T20:00:00Z"));
        stubMessageIds();
        advanceToTimeStep();
        var draft = activeDraft();
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:20:00", sender);

        verifyNoInteractions(sender);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME");
        assertThat(getDraftField(draft, "time")).isNull();
    }

    @Test
    void shouldShowNoTimesTodayAndStayWaitingDateWhenClockAt23() throws Exception {
        clock.setInstant(Instant.parse("2026-12-26T23:00:00Z"));
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + TODAY, sender);

        var markupCaptor = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("wizard.no_times_today")),
                markupCaptor.capture());
        assertThat(buttons(markupCaptor.getValue())).hasSize(7);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("wizard.time.prompt")),
                any(InlineKeyboardMarkup.class));
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_DATE");
        assertThat(getDraftField(draft, "date")).isNull();
    }

    @Test
    void shouldSwitchToCustomTimeInputFromTimeStep() throws Exception {
        stubMessageIds();
        advanceToTimeStep();
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time-other", sender);

        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.time.custom_force_reply"), SOURCE_MESSAGE_ID);
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("wizard.time.custom_force_reply")),
                isNull());
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME_CUSTOM");
        assertThat(getDraftField(draft, "date")).isEqualTo(TODAY);
        assertThat(getDraftField(draft, "time")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId")).isEqualTo(LOCATION_FORCE_REPLY_ID);
    }

    @Test
    void shouldAcceptCustomTimeAndMoveToLocationStep() throws Exception {
        stubMessageIds();
        advanceToCustomTimeStep();
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "21:30", sender);

        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.location.force_reply"), SOURCE_MESSAGE_ID);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "time")).isEqualTo(LocalTime.of(21, 30));
        assertThat(getDraftField(draft, "forceReplyMessageId")).isEqualTo(MAX_PLAYERS_FORCE_REPLY_ID);
    }

    @Test
    void shouldNormalizeSingleDigitCustomTime() throws Exception {
        stubMessageIds();
        advanceToCustomTimeStep(TODAY.plusDays(1));

        wizard.handleText(USER_ID, CHAT_ID, "9:5", sender);

        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "time")).isEqualTo(LocalTime.of(9, 5));
        assertThat(getDraftField(draft, "time").toString()).isEqualTo("09:05");
    }

    @Test
    void shouldRejectPastCustomTimeForTodayAndStayOnCustomTimeStep() throws Exception {
        clock.setInstant(Instant.parse("2026-12-26T12:00:00Z"));
        stubMessageIds();
        advanceToCustomTimeStep();
        var draft = activeDraft();
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "10:00", sender);

        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.invalid_time"), SOURCE_MESSAGE_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME_CUSTOM");
        assertThat(getDraftField(draft, "time")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId"))
                .isEqualTo(MAX_PLAYERS_FORCE_REPLY_ID);
    }

    @Test
    void shouldAcceptFutureCustomTimeForToday() throws Exception {
        clock.setInstant(Instant.parse("2026-12-26T12:00:00Z"));
        stubMessageIds();
        advanceToCustomTimeStep();
        var draft = activeDraft();
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "14:00", sender);

        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.location.force_reply"), SOURCE_MESSAGE_ID);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "time")).isEqualTo(LocalTime.of(14, 0));
    }

    @Test
    void shouldAcceptPastCustomTimeForTomorrow() throws Exception {
        clock.setInstant(Instant.parse("2026-12-26T12:00:00Z"));
        stubMessageIds();
        advanceToCustomTimeStep(TODAY.plusDays(1));
        var draft = activeDraft();
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "10:00", sender);

        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.location.force_reply"), SOURCE_MESSAGE_ID);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "time")).isEqualTo(LocalTime.of(10, 0));
    }

    @Test
    void shouldRejectOutOfRangeCustomTimeAndStayOnCustomTimeStep() throws Exception {
        stubMessageIds();
        advanceToCustomTimeStep();
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "25:00", sender);

        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.invalid_time"), SOURCE_MESSAGE_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME_CUSTOM");
        assertThat(getDraftField(draft, "time")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId")).isEqualTo(MAX_PLAYERS_FORCE_REPLY_ID);
    }

    @Test
    void shouldRejectMalformedCustomTimeAndStayOnCustomTimeStep() throws Exception {
        stubMessageIds();
        advanceToCustomTimeStep();
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "invalid", sender);

        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.invalid_time"), SOURCE_MESSAGE_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME_CUSTOM");
        assertThat(getDraftField(draft, "time")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId")).isEqualTo(MAX_PLAYERS_FORCE_REPLY_ID);
    }

    @Test
    void shouldIgnoreOtherTimeCallbackWhenNotWaitingForTime() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        var draft = activeDraft();
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time-other", sender);

        verifyNoInteractions(sender);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "time")).isEqualTo(TIME);
    }

    @Test
    void shouldAskForLocationWithForceReplyAfterTimeCallback() {
        stubMessageIds();
        advanceToTimeStep();

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:20:00", sender);

        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.location.force_reply"), SOURCE_MESSAGE_ID);
    }

    @Test
    void shouldAcceptLocationAndAskForMaxPlayers() {
        stubMessageIds();
        advanceToLocationStep();

        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);

        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.max_players.prompt")), isNull());
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.max_players.force_reply"), SOURCE_MESSAGE_ID);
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
        verify(matchChatService).record(matchId, CHAT_ID);
        verify(notificationService).sendPoll(matchId, CHAT_ID, sender);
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
    void shouldContinueConfirmationWhenSendingAttendancePollFails() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(
                        matchId, LocalDateTime.of(today, TIME), "Поле 1", 10, MatchStatus.SCHEDULED, null));
        doThrow(new RuntimeException("poll failed"))
                .when(notificationService).sendPoll(matchId, CHAT_ID, sender);

        assertThatCode(() -> wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:confirm", sender))
                .doesNotThrowAnyException();

        verify(matchChatService).record(matchId, CHAT_ID);
        verify(notificationService).sendPoll(matchId, CHAT_ID, sender);
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("create_match.success", matchId)),
                isNull());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldContinueConfirmationWhenRecordingTelegramChatFails() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(
                        matchId, LocalDateTime.of(today, TIME), "Поле 1", 10, MatchStatus.SCHEDULED, null));
        doThrow(new RuntimeException("state store unavailable"))
                .when(matchChatService).record(matchId, CHAT_ID);

        assertThatCode(() -> wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:confirm", sender))
                .doesNotThrowAnyException();

        verify(matchService).create(new CreateMatchCommand(
                LocalDateTime.of(today, TIME), "Поле 1", 10));
        verify(matchChatService).record(matchId, CHAT_ID);
        verify(notificationService).sendPoll(matchId, CHAT_ID, sender);
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("create_match.success", matchId)),
                isNull());
        verify(sender).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldKeepDraftForRetryWhenMatchCreationFails() throws Exception {
        stubMessageIds();
        advanceToConfirmStep();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenThrow(new IllegalArgumentException("failed"));

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        var markupCaptor = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.error")), markupCaptor.capture());
        var buttons = buttons(markupCaptor.getValue());
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly("wizard:confirm", "wizard:cancel");
        verify(sender).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        assertThat(draftCount()).isEqualTo(1);
        clearInvocations(sender);
        wizard.handleText(USER_ID, CHAT_ID, "ignored", sender);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldRefreshLastActivityAtWhenConfirmFails() throws Exception {
        clock.setInstant(Instant.parse("2030-01-01T10:00:00Z"));
        stubMessageIds();
        advanceToConfirmStep();
        clock.advance(Duration.ofMinutes(20));
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenThrow(new IllegalArgumentException("failed"));

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);
        clearInvocations(sender);
        clock.advance(Duration.ofMinutes(20));

        wizard.expireDrafts(sender);

        assertThat(draftCount()).isEqualTo(1);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldCreateMatchOnConfirmRetryAfterFailure() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenThrow(new IllegalArgumentException("failed"))
                .thenReturn(new Match(
                        matchId, LocalDateTime.of(today, TIME), "Поле 1", 10, MatchStatus.SCHEDULED, null));

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.error")), any(InlineKeyboardMarkup.class));
        assertThat(draftCount()).isEqualTo(1);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        verify(matchService, times(2)).create(new CreateMatchCommand(
                LocalDateTime.of(today, TIME), "Поле 1", 10));
        verify(sender, times(1)).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("create_match.success", matchId)),
                isNull());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldSendNewErrorKeyboardWhenEditingErrorFails() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenThrow(new IllegalArgumentException("failed"))
                .thenReturn(new Match(
                        matchId, LocalDateTime.of(today, TIME), "Поле 1", 10, MatchStatus.SCHEDULED, null));
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(
                        eq(CHAT_ID),
                        eq(PROMPT_MESSAGE_ID),
                        eq(msg("wizard.error")),
                        any(InlineKeyboardMarkup.class));

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        var markupCaptor = ArgumentCaptor.forClass(ReplyKeyboard.class);
        verify(sender).sendMessage(eq(CHAT_ID), eq(msg("wizard.error")), markupCaptor.capture());
        assertThat(markupCaptor.getValue()).isInstanceOf(InlineKeyboardMarkup.class);
        var buttons = buttons((InlineKeyboardMarkup) markupCaptor.getValue());
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly("wizard:confirm", "wizard:cancel");
        verify(sender).deleteMessage(CHAT_ID, PROMPT_MESSAGE_ID);
        assertThat(draftCount()).isEqualTo(1);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        verify(sender).editMessageText(
                eq(CHAT_ID), eq(13), eq(msg("create_match.success", matchId)), isNull());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldNotAllowRetryWhileErrorUiRestoreIsInProgress() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenThrow(new IllegalArgumentException("failed"))
                .thenReturn(new Match(
                        matchId,
                        LocalDateTime.of(today, TIME),
                        "Поле 1",
                        10,
                        MatchStatus.SCHEDULED,
                        null));
        var errorEditEntered = new CountDownLatch(1);
        var releaseErrorEdit = new CountDownLatch(1);
        doAnswer(invocation -> {
            if (msg("wizard.error").equals(invocation.getArgument(2))) {
                errorEditEntered.countDown();
                if (!releaseErrorEdit.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("timed out waiting to release error UI restore");
                }
            }
            return null;
        }).when(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), anyString(), any());

        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(
                    () -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender));
            assertThat(errorEditEntered.await(5, TimeUnit.SECONDS)).isTrue();

            var second = executor.submit(
                    () -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender));
            second.get(5, TimeUnit.SECONDS);
            verify(matchService, times(1)).create(new CreateMatchCommand(
                    LocalDateTime.of(today, TIME), "Поле 1", 10));

            releaseErrorEdit.countDown();
            first.get(5, TimeUnit.SECONDS);
        } finally {
            releaseErrorEdit.countDown();
            executor.shutdownNow();
        }

        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.error")),
                any(InlineKeyboardMarkup.class));
        assertThat(draftCount()).isEqualTo(1);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        verify(matchService, times(2)).create(new CreateMatchCommand(
                LocalDateTime.of(today, TIME), "Поле 1", 10));
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("create_match.success", matchId)),
                isNull());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldFallBackToSendingSuccessMessageWhenSuccessEditFails() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(
                        matchId,
                        LocalDateTime.of(today, TIME),
                        "Поле 1",
                        10,
                        MatchStatus.SCHEDULED,
                        null));
        when(sender.sendMessage(CHAT_ID, msg("create_match.success", matchId), null))
                .thenReturn(13);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(
                        CHAT_ID,
                        PROMPT_MESSAGE_ID,
                        msg("create_match.success", matchId),
                        null);

        assertThatCode(() -> wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:confirm", sender))
                .doesNotThrowAnyException();

        verify(sender).sendMessage(
                CHAT_ID, msg("create_match.success", matchId), null);
        verify(sender).deleteMessage(CHAT_ID, PROMPT_MESSAGE_ID);
        assertThat(draftCount()).isZero();

        clearInvocations(sender, matchService);
        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);
        verifyNoInteractions(sender, matchService);
    }

    @Test
    void shouldRemoveDraftWhenDeletingStaleConfirmMessageFails() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(
                        matchId,
                        LocalDateTime.of(today, TIME),
                        "Поле 1",
                        10,
                        MatchStatus.SCHEDULED,
                        null));
        when(sender.sendMessage(CHAT_ID, msg("create_match.success", matchId), null))
                .thenReturn(13);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(
                        CHAT_ID,
                        PROMPT_MESSAGE_ID,
                        msg("create_match.success", matchId),
                        null);
        doThrow(new RuntimeException("delete failed"))
                .when(sender)
                .deleteMessage(CHAT_ID, PROMPT_MESSAGE_ID);

        assertThatCode(() -> wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:confirm", sender))
                .doesNotThrowAnyException();

        verify(sender).sendMessage(
                CHAT_ID, msg("create_match.success", matchId), null);
        verify(sender).deleteMessage(CHAT_ID, PROMPT_MESSAGE_ID);
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldRemoveDraftWhenSuccessEditAndFallbackSendBothFail() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(
                        matchId,
                        LocalDateTime.of(today, TIME),
                        "Поле 1",
                        10,
                        MatchStatus.SCHEDULED,
                        null));
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(
                        CHAT_ID,
                        PROMPT_MESSAGE_ID,
                        msg("create_match.success", matchId),
                        null);
        doThrow(new RuntimeException("send failed"))
                .when(sender)
                .sendMessage(CHAT_ID, msg("create_match.success", matchId), null);

        assertThatCode(() -> wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:confirm", sender))
                .doesNotThrowAnyException();

        verify(sender).editMessageText(
                CHAT_ID,
                PROMPT_MESSAGE_ID,
                msg("create_match.success", matchId),
                null);
        verify(sender).sendMessage(
                CHAT_ID, msg("create_match.success", matchId), null);
        verify(sender, never()).deleteMessage(CHAT_ID, PROMPT_MESSAGE_ID);
        assertThat(draftCount()).isZero();

        clearInvocations(sender, matchService);
        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);
        verifyNoInteractions(sender, matchService);
    }

    @Test
    void shouldNotCancelWhileConfirmIsInProgress() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        var createEntered = new CountDownLatch(1);
        var releaseCreate = new CountDownLatch(1);
        when(matchService.create(any(CreateMatchCommand.class))).thenAnswer(invocation -> {
            createEntered.countDown();
            if (!releaseCreate.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timed out waiting to release match creation");
            }
            return new Match(
                    matchId, LocalDateTime.of(today, TIME), "Поле 1", 10, MatchStatus.SCHEDULED, null);
        });
        clearInvocations(sender);

        var executor = Executors.newSingleThreadExecutor();
        try {
            var confirm = executor.submit(
                    () -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender));
            assertThat(createEntered.await(5, TimeUnit.SECONDS)).isTrue();

            wizard.cancel(USER_ID, CHAT_ID, sender);

            verify(sender).sendMessage(
                    eq(CHAT_ID), eq(msg("wizard.confirm_in_progress")), isNull());
            assertThat(draftCount()).isEqualTo(1);

            releaseCreate.countDown();
            confirm.get(5, TimeUnit.SECONDS);
        } finally {
            releaseCreate.countDown();
            executor.shutdownNow();
        }

        verify(matchService, times(1)).create(new CreateMatchCommand(
                LocalDateTime.of(today, TIME), "Поле 1", 10));
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("create_match.success", matchId)),
                isNull());
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.cancelled")), isNull());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldNotStartWhileConfirmIsInProgress() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        var createEntered = new CountDownLatch(1);
        var releaseCreate = new CountDownLatch(1);
        when(matchService.create(any(CreateMatchCommand.class))).thenAnswer(invocation -> {
            createEntered.countDown();
            if (!releaseCreate.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timed out waiting to release match creation");
            }
            return new Match(
                    matchId, LocalDateTime.of(today, TIME), "Поле 1", 10, MatchStatus.SCHEDULED, null);
        });
        clearInvocations(sender);

        var executor = Executors.newSingleThreadExecutor();
        try {
            var confirm = executor.submit(
                    () -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender));
            assertThat(createEntered.await(5, TimeUnit.SECONDS)).isTrue();

            wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);

            verify(sender).sendMessage(
                    eq(CHAT_ID), eq(msg("wizard.confirm_in_progress")), isNull());
            assertThat(draftCount()).isEqualTo(1);

            releaseCreate.countDown();
            confirm.get(5, TimeUnit.SECONDS);
        } finally {
            releaseCreate.countDown();
            executor.shutdownNow();
        }

        verify(matchService, times(1)).create(new CreateMatchCommand(
                LocalDateTime.of(today, TIME), "Поле 1", 10));
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("create_match.success", matchId)),
                isNull());
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.cancelled")), isNull());
        verify(sender, never()).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.date.prompt")), any(ReplyKeyboard.class));
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldStartNewWizardWhenPreviousCleanupEditFails() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clearInvocations(sender);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.cancelled"), null);

        assertThatCode(() -> wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender))
                .doesNotThrowAnyException();

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.cancelled"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.date.prompt")), any(ReplyKeyboard.class));
        assertThat(draftCount()).isEqualTo(1);
    }

    @Test
    void shouldRemoveDraftWhenCancelCleanupEditFails() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clearInvocations(sender);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.cancelled"), null);

        assertThatCode(() -> wizard.cancel(USER_ID, CHAT_ID, sender))
                .doesNotThrowAnyException();

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.cancelled"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender, never()).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.not_active")), isNull());
        assertThat(draftCount()).isZero();

        clearInvocations(sender);
        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldIgnoreExpiredDraftWhenCleanupEditFails() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);

        assertThatCode(() -> wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:date:" + TODAY, sender))
                .doesNotThrowAnyException();

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("wizard.time.prompt")),
                any(InlineKeyboardMarkup.class));
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldConfirmOnlyOnceUnderConcurrentCallbacks() throws Exception {
        stubMessageIds();
        var today = advanceToConfirmStep();
        var matchId = UUID.randomUUID();
        var createEntered = new CountDownLatch(1);
        var releaseCreate = new CountDownLatch(1);
        when(matchService.create(any(CreateMatchCommand.class))).thenAnswer(invocation -> {
            createEntered.countDown();
            if (!releaseCreate.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timed out waiting to release match creation");
            }
            return new Match(
                    matchId, LocalDateTime.of(today, TIME), "Поле 1", 10, MatchStatus.SCHEDULED, null);
        });

        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(
                    () -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender));
            assertThat(createEntered.await(5, TimeUnit.SECONDS)).isTrue();
            var second = executor.submit(
                    () -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender));
            second.get(5, TimeUnit.SECONDS);
            releaseCreate.countDown();
            first.get(5, TimeUnit.SECONDS);
        } finally {
            releaseCreate.countDown();
            executor.shutdownNow();
        }

        verify(matchService, times(1)).create(new CreateMatchCommand(
                LocalDateTime.of(today, TIME), "Поле 1", 10));
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("create_match.success", matchId)),
                isNull());
        verify(sender).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldIgnoreLocationTextWhileTimeCallbackIsInFlight() throws Exception {
        stubMessageIds();
        var today = advanceToTimeStep();
        clearInvocations(sender);
        var callbackAtEdit = new CountDownLatch(1);
        var releaseCallback = new CountDownLatch(1);
        doAnswer(invocation -> {
            if (msg("wizard.location.prompt").equals(invocation.getArgument(2))) {
                callbackAtEdit.countDown();
                if (!releaseCallback.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("timed out waiting to release callback");
                }
            }
            return null;
        }).when(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), anyString(), any());

        var executor = Executors.newSingleThreadExecutor();
        try {
            var callback = executor.submit(
                    () -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:20:00", sender));
            assertThat(callbackAtEdit.await(5, TimeUnit.SECONDS)).isTrue();
            wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);
            releaseCallback.countDown();
            callback.get(5, TimeUnit.SECONDS);
        } finally {
            releaseCallback.countDown();
            executor.shutdownNow();
        }

        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.location.force_reply"), SOURCE_MESSAGE_ID);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        verify(sender, never()).sendForceReply(
                eq(CHAT_ID), eq(msg("wizard.max_players.force_reply")), any());
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);

        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.max_players.force_reply"), SOURCE_MESSAGE_ID);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "10", sender);

        verify(sender).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("wizard.confirm.prompt", today, TIME, "Поле 1", 10)),
                any(InlineKeyboardMarkup.class));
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

        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.invalid_location"), SOURCE_MESSAGE_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.max_players.prompt")), isNull());

        wizard.handleText(USER_ID, CHAT_ID, "Поле 2", sender);

        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.max_players.prompt")), isNull());
    }

    @Test
    void shouldRefreshTtlOnInvalidLocationRetry() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(29));

        wizard.handleText(USER_ID, CHAT_ID, "   ", sender);
        clearInvocations(sender);
        clock.advance(Duration.ofMinutes(11));

        wizard.expireDrafts(sender);

        assertThat(draftCount()).isEqualTo(1);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldRefreshTtlOnInvalidMaxPlayersRetry() throws Exception {
        stubMessageIds();
        advanceToMaxPlayersStep();
        clock.advance(Duration.ofMinutes(29));

        wizard.handleText(USER_ID, CHAT_ID, "abc", sender);
        clearInvocations(sender);
        clock.advance(Duration.ofMinutes(11));

        wizard.expireDrafts(sender);

        assertThat(draftCount()).isEqualTo(1);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldRejectInvalidMaxPlayersAndStayOnMaxPlayersStep() {
        stubMessageIds();
        advanceToMaxPlayersStep();

        for (var invalid : List.of("abc", "0", "-1")) {
            wizard.handleText(USER_ID, CHAT_ID, invalid, sender);
        }

        verify(sender, times(3)).sendForceReply(
                CHAT_ID, msg("wizard.invalid_max_players"), SOURCE_MESSAGE_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                argThat(text -> text != null && text.startsWith("Создать матч")),
                isNull());
    }

    @Test
    void shouldIgnoreDateCallbackInThePast() throws Exception {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        clearInvocations(sender);

        wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:date:" + TODAY.minusDays(1), sender);

        verifyNoInteractions(sender);
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_DATE");
        assertThat(getDraftField(draft, "date")).isNull();
    }

    @Test
    void shouldIgnoreDateCallbackBeyondAllowedRange() throws Exception {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        clearInvocations(sender);

        wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:date:" + TODAY.plusDays(7), sender);

        verifyNoInteractions(sender);
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_DATE");
        assertThat(getDraftField(draft, "date")).isNull();
    }

    @Test
    void shouldIgnoreTimeCallbackOutsidePresetTimes() throws Exception {
        stubMessageIds();
        advanceToTimeStep();
        var draft = activeDraft();
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:03:00", sender);

        verifyNoInteractions(sender);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME");
        assertThat(getDraftField(draft, "time")).isNull();
    }

    @Test
    void shouldIgnoreMalformedDateCallback() throws Exception {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        clearInvocations(sender);

        assertThatCode(() -> wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:date:not-a-date", sender))
                .doesNotThrowAnyException();

        verifyNoInteractions(sender);
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_DATE");
        assertThat(getDraftField(draft, "date")).isNull();
    }

    @Test
    void shouldIgnoreMalformedTimeCallback() throws Exception {
        stubMessageIds();
        advanceToTimeStep();
        var draft = activeDraft();
        clearInvocations(sender);

        assertThatCode(() -> wizard.handleCallback(
                USER_ID, CHAT_ID, "wizard:time:25:99", sender))
                .doesNotThrowAnyException();

        verifyNoInteractions(sender);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME");
        assertThat(getDraftField(draft, "time")).isNull();
    }

    @Test
    void shouldIgnoreTimeCallbackBeforeDateStep() {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:20:00", sender);

        verifyNoInteractions(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + TODAY, sender);
        verify(sender).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.time.prompt")), any(InlineKeyboardMarkup.class));
    }

    @Test
    void shouldIgnoreDateCallbackWhenNotWaitingForDate() throws Exception {
        stubMessageIds();
        advanceToTimeStep();
        var draft = activeDraft();
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + TODAY, sender);

        verifyNoInteractions(sender);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME");
    }

    @Test
    void shouldIgnoreTimeCallbackWhenNotWaitingForTime() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        var draft = activeDraft();
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:21:00", sender);

        verifyNoInteractions(sender);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "time")).isEqualTo(TIME);
    }

    @Test
    void shouldIgnoreConfirmCallbackBeforeDateStep() {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        verifyNoInteractions(matchService, sender);
    }

    @Test
    void shouldIgnoreConfirmCallbackAtTimeStep() {
        stubMessageIds();
        advanceToTimeStep();
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        verifyNoInteractions(matchService, sender);
    }

    @Test
    void shouldIgnoreConfirmCallbackWhenRequiredFieldsAreMissing() throws Exception {
        stubMessageIds();
        advanceToConfirmStep();
        setDraftField(activeDraft(), "location", null);
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:confirm", sender);

        verifyNoInteractions(matchService, sender);
    }

    @Test
    void shouldIsolateDraftsByChatAndUser() {
        when(sender.sendMessage(eq(1L), anyString(), any(ReplyKeyboard.class))).thenReturn(10);
        wizard.start(2L, 1L, SOURCE_MESSAGE_ID, sender);
        clearInvocations(sender);

        wizard.handleText(2L, 3L, "Поле 1", sender);
        wizard.handleCallback(2L, 3L, "wizard:date:" + TODAY, sender);
        wizard.handleText(99L, 1L, "Поле 1", sender);

        verifyNoInteractions(sender);
    }

    @Test
    void shouldCleanUpPreviousDraftWhenStartingAgain() {
        stubMessageIds();
        advanceToLocationStep();
        clearInvocations(sender);

        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.cancelled"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.date.prompt")), any(ReplyKeyboard.class));
    }

    @Test
    void shouldSerializeConcurrentStartsForSameKey() throws Exception {
        var firstSendEntered = new CountDownLatch(1);
        var releaseFirstSend = new CountDownLatch(1);
        var sendCount = new AtomicInteger();
        when(sender.sendMessage(
                eq(CHAT_ID), eq(msg("wizard.date.prompt")), any(ReplyKeyboard.class)))
                .thenAnswer(invocation -> {
                    var call = sendCount.incrementAndGet();
                    if (call == 1) {
                        firstSendEntered.countDown();
                        if (!releaseFirstSend.await(5, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("timed out waiting to release first start");
                        }
                        return PROMPT_MESSAGE_ID;
                    }
                    return 13;
                });

        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(
                    () -> wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender));
            assertThat(firstSendEntered.await(5, TimeUnit.SECONDS)).isTrue();
            var second = executor.submit(
                    () -> wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender));
            releaseFirstSend.countDown();
            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
        } finally {
            releaseFirstSend.countDown();
            executor.shutdownNow();
        }

        assertThat(draftCount()).isEqualTo(1);
        assertThat(getDraftField(activeDraft(), "messageId")).isIn(PROMPT_MESSAGE_ID, 13);
        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.cancelled"), null);
    }

    @Test
    void shouldCleanUpPreviousForceReplyOnInvalidLocationRetry() {
        stubMessageIds();
        advanceToLocationStep();
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "   ", sender);

        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.invalid_location"), SOURCE_MESSAGE_ID);

        clearInvocations(sender);
        wizard.handleText(USER_ID, CHAT_ID, "", sender);

        verify(sender).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.invalid_location"), SOURCE_MESSAGE_ID);
    }

    @Test
    void shouldReplyWhenCancellingWithoutActiveDraft() {
        wizard.cancel(USER_ID, CHAT_ID, sender);

        verify(sender).sendMessage(eq(CHAT_ID), eq(msg("wizard.not_active")), isNull());
    }

    @Test
    void shouldCancelActiveDraftWithCancelledMessage() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clearInvocations(sender);

        wizard.cancel(USER_ID, CHAT_ID, sender);

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.cancelled"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender, never()).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.not_active")), any());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldCancelExpiredDraftWithExpiredMessage() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);

        wizard.cancel(USER_ID, CHAT_ID, sender);

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender, never()).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.not_active")), any());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldCancelSilentlyWithoutMessageWhenNoDraft() {
        wizard.cancelSilently(USER_ID, CHAT_ID, sender);

        verifyNoInteractions(sender);
    }

    @Test
    void shouldCancelSilentlyAndCleanUpActiveDraft() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clearInvocations(sender);

        wizard.cancelSilently(USER_ID, CHAT_ID, sender);

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.cancelled"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender, never()).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.not_active")), any());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldCancelSilentlyExpiredDraftWithExpiredMessage() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);

        wizard.cancelSilently(USER_ID, CHAT_ID, sender);

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender, never()).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.not_active")), any());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldCleanUpExpiredDraftAndIgnoreCallback() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);

        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + TODAY, sender);

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.time.prompt")),
                any(InlineKeyboardMarkup.class));

        clearInvocations(sender);
        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldCleanUpExpiredDraftWhenStartingAgain() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);

        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender).sendMessage(
                eq(CHAT_ID), eq(msg("wizard.date.prompt")), any(ReplyKeyboard.class));
    }

    @Test
    void shouldIgnoreTextWithoutActiveDraft() {
        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);

        verifyNoInteractions(sender);
    }

    @Test
    void shouldIgnoreUnknownCallbackData() {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        clearInvocations(sender);

        assertThatCode(() -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:unknown", sender))
                .doesNotThrowAnyException();
        verifyNoInteractions(sender);
    }

    @Test
    void shouldExpireDraftAndCleanUpWhenExpiring() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);

        wizard.expireDrafts(sender);

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldRetainConfirmingDraftWhenExpiring() throws Exception {
        stubMessageIds();
        advanceToConfirmStep();
        var draft = activeDraft();
        ((AtomicBoolean) getDraftField(draft, "confirming")).set(true);
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);

        wizard.expireDrafts(sender);

        assertThat(draftCount()).isEqualTo(1);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldRemoveExpiredDraftWithoutCleanupWhenSenderIsNull() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);

        wizard.expireDrafts(null);

        assertThat(draftCount()).isZero();
        verifyNoInteractions(sender);
    }

    @Test
    void shouldNotExpireFreshDraft() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(29));
        clearInvocations(sender);

        wizard.expireDrafts(sender);

        assertThat(draftCount()).isEqualTo(1);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldNotThrowWhenExpiredDraftCleanupFails() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);
        doThrow(new RuntimeException("delete failed"))
                .when(sender)
                .deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);

        assertThatCode(() -> wizard.expireDrafts(sender)).doesNotThrowAnyException();

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldCleanUpExpiredDraftAndIgnoreText() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        clock.advance(Duration.ofMinutes(31));
        clearInvocations(sender);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);

        assertThatCode(() -> wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender))
                .doesNotThrowAnyException();

        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.expired"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.max_players.prompt")), isNull());
        verify(sender, never()).sendForceReply(
                eq(CHAT_ID), eq(msg("wizard.max_players.force_reply")), any());
        assertThat(draftCount()).isZero();
    }

    @Test
    void shouldIgnoreTextWhileWaitingForDate() throws Exception {
        stubMessageIds();
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);

        verifyNoInteractions(sender);
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_DATE");
        assertThat(getDraftField(draft, "location")).isNull();
        assertThat(getDraftField(draft, "maxPlayers")).isNull();
    }

    @Test
    void shouldIgnoreTextWhileWaitingForTime() throws Exception {
        stubMessageIds();
        advanceToTimeStep();
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender);

        verifyNoInteractions(sender);
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME");
        assertThat(getDraftField(draft, "time")).isNull();
        assertThat(getDraftField(draft, "location")).isNull();
    }

    @Test
    void shouldIgnoreTextWhileConfirming() throws Exception {
        stubMessageIds();
        advanceToConfirmStep();
        clearInvocations(sender);

        wizard.handleText(USER_ID, CHAT_ID, "20", sender);

        verifyNoInteractions(sender);
        var draft = activeDraft();
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("CONFIRM");
        assertThat(getDraftField(draft, "maxPlayers")).isEqualTo(10);
    }

    @Test
    void shouldKeepWaitingTimeWhenLocationForceReplySendFails() throws Exception {
        stubMessageIds();
        advanceToTimeStep();
        var draft = activeDraft();
        clearInvocations(sender);
        doThrow(new RuntimeException("send failed"))
                .when(sender)
                .sendForceReply(
                        eq(CHAT_ID), eq(msg("wizard.location.force_reply")), eq(SOURCE_MESSAGE_ID));

        assertThatCode(() -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:20:00", sender))
                .doesNotThrowAnyException();

        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.location.force_reply"), SOURCE_MESSAGE_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.location.prompt")), isNull());
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME");
        assertThat(getDraftField(draft, "time")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId")).isNull();
    }

    @Test
    void shouldKeepWaitingTimeWhenLocationPromptEditFails() throws Exception {
        stubMessageIds();
        advanceToTimeStep();
        var draft = activeDraft();
        clearInvocations(sender);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.location.prompt"), null);

        assertThatCode(() -> wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time:20:00", sender))
                .doesNotThrowAnyException();

        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.location.force_reply"), SOURCE_MESSAGE_ID);
        verify(sender).editMessageText(
                CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.location.prompt"), null);
        verify(sender).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_TIME");
        assertThat(getDraftField(draft, "time")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId")).isNull();
    }

    @Test
    void shouldKeepWaitingLocationWhenMaxPlayersForceReplySendFails() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        var draft = activeDraft();
        clearInvocations(sender);
        doThrow(new RuntimeException("send failed"))
                .when(sender)
                .sendForceReply(
                        eq(CHAT_ID),
                        eq(msg("wizard.max_players.force_reply")),
                        eq(SOURCE_MESSAGE_ID));

        assertThatCode(() -> wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender))
                .doesNotThrowAnyException();

        verify(sender).sendForceReply(
                CHAT_ID,
                msg("wizard.max_players.force_reply"),
                SOURCE_MESSAGE_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.max_players.prompt")), isNull());
        verify(sender, never()).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "location")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId")).isEqualTo(LOCATION_FORCE_REPLY_ID);
    }

    @Test
    void shouldKeepWaitingLocationWhenMaxPlayersPromptEditFails() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        var draft = activeDraft();
        clearInvocations(sender);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(CHAT_ID, PROMPT_MESSAGE_ID, msg("wizard.max_players.prompt"), null);

        assertThatCode(() -> wizard.handleText(USER_ID, CHAT_ID, "Поле 1", sender))
                .doesNotThrowAnyException();

        verify(sender).sendForceReply(
                CHAT_ID,
                msg("wizard.max_players.force_reply"),
                SOURCE_MESSAGE_ID);
        verify(sender).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        verify(sender, never()).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "location")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId")).isEqualTo(LOCATION_FORCE_REPLY_ID);
    }

    @Test
    void shouldKeepWaitingMaxPlayersWhenConfirmPromptEditFails() throws Exception {
        stubMessageIds();
        var today = advanceToMaxPlayersStep();
        var draft = activeDraft();
        clearInvocations(sender);
        doThrow(new RuntimeException("edit failed"))
                .when(sender)
                .editMessageText(
                        eq(CHAT_ID),
                        eq(PROMPT_MESSAGE_ID),
                        eq(msg("wizard.confirm.prompt", today, TIME, "Поле 1", 10)),
                        any(InlineKeyboardMarkup.class));

        assertThatCode(() -> wizard.handleText(USER_ID, CHAT_ID, "10", sender))
                .doesNotThrowAnyException();

        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(PROMPT_MESSAGE_ID),
                eq(msg("wizard.confirm.prompt", today, TIME, "Поле 1", 10)),
                any(InlineKeyboardMarkup.class));
        verify(sender, never()).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_MAX_PLAYERS");
        assertThat(getDraftField(draft, "maxPlayers")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId")).isEqualTo(MAX_PLAYERS_FORCE_REPLY_ID);
    }

    @Test
    void shouldKeepForceReplyAndStepWhenInvalidLocationRetrySendFails() throws Exception {
        stubMessageIds();
        advanceToLocationStep();
        var draft = activeDraft();
        clearInvocations(sender);
        doThrow(new RuntimeException("send failed"))
                .when(sender)
                .sendForceReply(CHAT_ID, msg("wizard.invalid_location"), SOURCE_MESSAGE_ID);

        assertThatCode(() -> wizard.handleText(USER_ID, CHAT_ID, "   ", sender))
                .doesNotThrowAnyException();

        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.invalid_location"), SOURCE_MESSAGE_ID);
        verify(sender, never()).deleteMessage(CHAT_ID, LOCATION_FORCE_REPLY_ID);
        verify(sender, never()).editMessageText(
                eq(CHAT_ID), eq(PROMPT_MESSAGE_ID), eq(msg("wizard.max_players.prompt")), isNull());
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_LOCATION");
        assertThat(getDraftField(draft, "forceReplyMessageId")).isEqualTo(LOCATION_FORCE_REPLY_ID);
    }

    @Test
    void shouldKeepForceReplyAndStepWhenInvalidMaxPlayersRetrySendFails() throws Exception {
        stubMessageIds();
        advanceToMaxPlayersStep();
        var draft = activeDraft();
        clearInvocations(sender);
        doThrow(new RuntimeException("send failed"))
                .when(sender)
                .sendForceReply(
                        CHAT_ID, msg("wizard.invalid_max_players"), SOURCE_MESSAGE_ID);

        assertThatCode(() -> wizard.handleText(USER_ID, CHAT_ID, "abc", sender))
                .doesNotThrowAnyException();

        verify(sender).sendForceReply(
                CHAT_ID, msg("wizard.invalid_max_players"), SOURCE_MESSAGE_ID);
        verify(sender, never()).deleteMessage(CHAT_ID, MAX_PLAYERS_FORCE_REPLY_ID);
        assertThat(getDraftField(draft, "step").toString()).isEqualTo("WAITING_MAX_PLAYERS");
        assertThat(getDraftField(draft, "maxPlayers")).isNull();
        assertThat(getDraftField(draft, "forceReplyMessageId")).isEqualTo(MAX_PLAYERS_FORCE_REPLY_ID);
    }

    private void stubMessageIds() {
        when(sender.sendMessage(eq(CHAT_ID), anyString(), any(ReplyKeyboard.class)))
                .thenReturn(PROMPT_MESSAGE_ID, 13, 14, 15, 16);
        lenient().when(sender.sendForceReply(
                        eq(CHAT_ID), anyString(), eq(SOURCE_MESSAGE_ID)))
                .thenReturn(
                        LOCATION_FORCE_REPLY_ID,
                        MAX_PLAYERS_FORCE_REPLY_ID,
                        13,
                        14,
                        15,
                        16);
    }

    private LocalDate advanceToTimeStep() {
        var today = LocalDate.now(clock);
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + today, sender);
        return today;
    }

    private LocalDate advanceToCustomTimeStep() {
        var today = advanceToTimeStep();
        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time-other", sender);
        return today;
    }

    private LocalDate advanceToCustomTimeStep(LocalDate date) {
        wizard.start(USER_ID, CHAT_ID, SOURCE_MESSAGE_ID, sender);
        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:date:" + date, sender);
        wizard.handleCallback(USER_ID, CHAT_ID, "wizard:time-other", sender);
        return date;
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

    private Object activeDraft() throws Exception {
        var field = TelegramWizard.class.getDeclaredField("drafts");
        field.setAccessible(true);
        var drafts = (Map<?, ?>) field.get(wizard);
        assertThat(drafts).hasSize(1);
        return drafts.values().iterator().next();
    }

    private int draftCount() throws Exception {
        var field = TelegramWizard.class.getDeclaredField("drafts");
        field.setAccessible(true);
        return ((Map<?, ?>) field.get(wizard)).size();
    }

    private static Object getDraftField(Object draft, String fieldName) throws Exception {
        var field = draft.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(draft);
    }

    private static void setDraftField(Object draft, String fieldName, Object value) throws Exception {
        var field = draft.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(draft, value);
    }

    private static List<InlineKeyboardButton> buttons(InlineKeyboardMarkup keyboard) {
        return keyboard.getKeyboard().stream()
                .flatMap(row -> row.stream())
                .toList();
    }
}
