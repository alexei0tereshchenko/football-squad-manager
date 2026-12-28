package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.attendance.AttendanceService;
import com.footballsquad.attendance.AttendanceStatus;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.telegram.internal.TelegramMatchChatService;
import com.footballsquad.telegram.internal.TelegramMatchNotificationService;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import com.footballsquad.telegram.internal.TelegramPlayerBindingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({TestcontainersConfiguration.class, TelegramMatchNotificationServiceTest.SenderConfiguration.class})
class TelegramMatchNotificationServiceTest {

    private static final long CHAT_ID = -100123L;
    private static final long USER_ID = 1001L;
    private static final int POLL_MESSAGE_ID = 777;
    private static final LocalDateTime SCHEDULED_AT = LocalDateTime.of(2026, 12, 27, 20, 30);
    private static final Locale LOCALE = Locale.forLanguageTag("ru");
    private static final String DATE_TEXT = "27.12 20:30";

    @Autowired
    TelegramMatchNotificationService notificationService;

    @Autowired
    MatchService matchService;

    @Autowired
    TelegramMatchChatService matchChatService;

    @Autowired
    AttendanceService attendanceService;

    @Autowired
    TelegramPlayerBindingService bindingService;

    @Autowired
    TelegramMessageSender sender;

    private final ResourceBundleMessageSource messages = TestTelegramMessages.newMessageSource();

    @BeforeEach
    void resetSender() {
        Mockito.reset(sender);
        clearInvocations(sender);
    }

    @Test
    void shouldSendPollWithInlineKeyboardAndRecordMessageId() {
        var match = createMatch();
        when(sender.sendMessage(eq(CHAT_ID), any(), any(ReplyKeyboard.class)))
                .thenReturn(POLL_MESSAGE_ID);

        notificationService.sendPoll(match.id(), CHAT_ID, sender);

        var textCaptor = ArgumentCaptor.forClass(String.class);
        var markupCaptor = ArgumentCaptor.forClass(ReplyKeyboard.class);
        verify(sender).sendMessage(eq(CHAT_ID), textCaptor.capture(), markupCaptor.capture());
        assertThat(textCaptor.getValue()).isEqualTo(
                msg("poll.message", DATE_TEXT, "Поле 1", "10"));
        assertThat(textCaptor.getValue()).contains("\u2014");
        assertThat(markupCaptor.getValue()).isInstanceOf(InlineKeyboardMarkup.class);
        var buttons = buttons((InlineKeyboardMarkup) markupCaptor.getValue());
        assertThat(buttons).hasSize(3);
        assertThat(buttons).extracting(InlineKeyboardButton::getText)
                .containsExactly(
                        msg("poll.button.going"),
                        msg("poll.button.maybe"),
                        msg("poll.button.not_going"));
        assertThat(buttons.get(0).getText()).contains("\u2705");
        assertThat(buttons.get(1).getText()).contains("\uD83E\uDD14");
        assertThat(buttons.get(2).getText()).contains("\u274C");
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly(
                        "attendance:vote:" + match.id() + ":GOING",
                        "attendance:vote:" + match.id() + ":MAYBE",
                        "attendance:vote:" + match.id() + ":NOT_GOING");
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getPollMessageId())
                .isEqualTo(POLL_MESSAGE_ID);
    }

    @Test
    void shouldStillSendPollWhenPersistingPollMappingFails() {
        var localMatchService = Mockito.mock(MatchService.class);
        var localChatService = Mockito.mock(TelegramMatchChatService.class);
        var localAttendanceService = Mockito.mock(AttendanceService.class);
        var localBindingService = Mockito.mock(TelegramPlayerBindingService.class);
        var localSender = Mockito.mock(TelegramMessageSender.class);
        var service = new TelegramMatchNotificationService(
                localMatchService,
                localChatService,
                localAttendanceService,
                localBindingService,
                messages);
        var match = new Match(
                UUID.randomUUID(),
                SCHEDULED_AT,
                "Поле 1",
                10,
                MatchStatus.SCHEDULED,
                null);
        when(localMatchService.findById(match.id())).thenReturn(Optional.of(match));
        when(localSender.sendMessage(eq(CHAT_ID), any(), any(ReplyKeyboard.class)))
                .thenReturn(POLL_MESSAGE_ID);
        doThrow(new RuntimeException("mapping failed"))
                .when(localChatService)
                .upsertWithPollMessage(match.id(), CHAT_ID, POLL_MESSAGE_ID);

        assertThatCode(() -> service.sendPoll(match.id(), CHAT_ID, localSender))
                .doesNotThrowAnyException();

        verify(localSender).sendMessage(eq(CHAT_ID), any(), any(ReplyKeyboard.class));
    }

    @Test
    void shouldNotSendPollForCancelledMatch() {
        var match = createMatch();
        matchService.cancel(match.id(), "rain");

        notificationService.sendPoll(match.id(), CHAT_ID, sender);

        verifyNoInteractions(sender);
    }

    @Test
    void shouldReturnNotRegisteredAndNotVoteWhenUnboundUserVotes() {
        var match = createMatch();
        matchChatService.upsertWithPollMessage(match.id(), CHAT_ID, POLL_MESSAGE_ID);

        var answer = notificationService.handleVoteCallback(
                9999L, CHAT_ID, match.id(), "GOING");

        assertThat(answer).isEqualTo(msg("poll.not_registered"));
        verifyNoInteractions(sender);
        assertThat(attendanceService.findByMatchId(match.id())).isEmpty();
    }

    @Test
    void shouldRecordVoteAndUpdatePollMessageForBoundUser() {
        var playerId = bindingService.registerOrBind(USER_ID, "Ivan", "Petrov");
        var match = createMatch();
        matchChatService.upsertWithPollMessage(match.id(), CHAT_ID, POLL_MESSAGE_ID);

        var answer = notificationService.handleVoteCallback(
                USER_ID, CHAT_ID, match.id(), "GOING");

        assertThat(answer).isNull();
        var attendances = attendanceService.findByMatchId(match.id());
        assertThat(attendances).hasSize(1);
        assertThat(attendances.get(0).playerId()).isEqualTo(playerId);
        assertThat(attendances.get(0).status()).isEqualTo(AttendanceStatus.GOING);

        var textCaptor = ArgumentCaptor.forClass(String.class);
        var markupCaptor = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editMessageText(
                eq(CHAT_ID),
                eq(POLL_MESSAGE_ID),
                textCaptor.capture(),
                markupCaptor.capture());
        assertThat(textCaptor.getValue()).isEqualTo(
                msg("poll.results", DATE_TEXT, "Поле 1", "10", "1", "0", "0"));
        assertThat(buttons(markupCaptor.getValue()))
                .extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly(
                        "attendance:vote:" + match.id() + ":GOING",
                        "attendance:vote:" + match.id() + ":MAYBE",
                        "attendance:vote:" + match.id() + ":NOT_GOING");
    }

    @Test
    void shouldEditPollMessageUsingMappedChatIdInsteadOfCallbackChatId() {
        var playerId = bindingService.registerOrBind(USER_ID, "Ivan", "Petrov");
        var match = createMatch();
        var mappedChatId = 100L;
        var callbackChatId = 200L;
        matchChatService.upsertWithPollMessage(match.id(), mappedChatId, POLL_MESSAGE_ID);

        var answer = notificationService.handleVoteCallback(
                USER_ID, callbackChatId, match.id(), "GOING");

        assertThat(answer).isNull();
        var attendances = attendanceService.findByMatchId(match.id());
        assertThat(attendances).hasSize(1);
        assertThat(attendances.get(0).playerId()).isEqualTo(playerId);
        verify(sender).editMessageText(
                eq(mappedChatId),
                eq(POLL_MESSAGE_ID),
                any(String.class),
                any(InlineKeyboardMarkup.class));
        verify(sender, never()).editMessageText(
                eq(callbackChatId),
                eq(POLL_MESSAGE_ID),
                any(String.class),
                any(InlineKeyboardMarkup.class));
    }

    @Test
    void shouldRecordVoteWithoutPollEditWhenMappingIsMissing() {
        var playerId = bindingService.registerOrBind(USER_ID, "Ivan", "Petrov");
        var match = createMatchWithoutMapping();

        var answer = notificationService.handleVoteCallback(
                USER_ID, CHAT_ID, match.id(), "GOING");

        assertThat(answer).isNull();
        var attendances = attendanceService.findByMatchId(match.id());
        assertThat(attendances).hasSize(1);
        assertThat(attendances.get(0).playerId()).isEqualTo(playerId);
        assertThat(attendances.get(0).status()).isEqualTo(AttendanceStatus.GOING);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldReturnMatchCancelledWhenVotingOnCancelledMatch() {
        bindingService.registerOrBind(USER_ID, "Ivan", "Petrov");
        var match = createMatch();
        matchChatService.upsertWithPollMessage(match.id(), CHAT_ID, POLL_MESSAGE_ID);
        matchService.cancel(match.id(), "rain");

        var answer = notificationService.handleVoteCallback(
                USER_ID, CHAT_ID, match.id(), "GOING");

        assertThat(answer).isEqualTo(msg("poll.match_cancelled"));
        verifyNoInteractions(sender);
        assertThat(attendanceService.findByMatchId(match.id())).isEmpty();
    }

    @Test
    void shouldUpdateCountsAndKeepSingleVoteWhenUserRevotes() {
        var playerId = bindingService.registerOrBind(USER_ID, "Ivan", "Petrov");
        var match = createMatch();
        matchChatService.upsertWithPollMessage(match.id(), CHAT_ID, POLL_MESSAGE_ID);

        assertThat(notificationService.handleVoteCallback(
                USER_ID, CHAT_ID, match.id(), "GOING")).isNull();
        assertThat(notificationService.handleVoteCallback(
                USER_ID, CHAT_ID, match.id(), "MAYBE")).isNull();

        var attendances = attendanceService.findByMatchId(match.id());
        assertThat(attendances).hasSize(1);
        assertThat(attendances.get(0).playerId()).isEqualTo(playerId);
        assertThat(attendances.get(0).status()).isEqualTo(AttendanceStatus.MAYBE);

        var textCaptor = ArgumentCaptor.forClass(String.class);
        verify(sender, times(2)).editMessageText(
                eq(CHAT_ID),
                eq(POLL_MESSAGE_ID),
                textCaptor.capture(),
                any(InlineKeyboardMarkup.class));
        assertThat(textCaptor.getAllValues()).containsExactly(
                msg("poll.results", DATE_TEXT, "Поле 1", "10", "1", "0", "0"),
                msg("poll.results", DATE_TEXT, "Поле 1", "10", "0", "1", "0"));
    }

    @Test
    void shouldSendReminderWithCurrentCounts() {
        bindingService.registerOrBind(USER_ID, "Ivan", "Petrov");
        var match = createMatch();
        notificationService.handleVoteCallback(
                USER_ID, CHAT_ID, match.id(), "GOING");
        verifyNoInteractions(sender);

        notificationService.sendReminder(match.id(), CHAT_ID, sender);

        var textCaptor = ArgumentCaptor.forClass(String.class);
        verify(sender).sendMessage(eq(CHAT_ID), textCaptor.capture(), isNull());
        assertThat(textCaptor.getValue())
                .isEqualTo(msg("poll.reminder", DATE_TEXT, "1", "0", "0"));
        assertThat(textCaptor.getValue())
                .contains("\u2705")
                .contains("\uD83E\uDD14")
                .contains("\u274C");
    }

    @Test
    void shouldPropagateReminderSendFailureForRetry() {
        var match = createMatch();
        doThrow(new RuntimeException("send failed"))
                .when(sender).sendMessage(eq(CHAT_ID), any(), any());

        assertThatThrownBy(() -> notificationService.sendReminder(match.id(), CHAT_ID, sender))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("send failed");
    }

    private Match createMatch() {
        var match = matchService.create(new CreateMatchCommand(SCHEDULED_AT, "Поле 1", 10));
        matchChatService.record(match.id(), CHAT_ID);
        return match;
    }

    private Match createMatchWithoutMapping() {
        return matchService.create(new CreateMatchCommand(SCHEDULED_AT, "Поле 1", 10));
    }

    private String msg(String key, Object... args) {
        return messages.getMessage(key, args, LOCALE);
    }

    private static List<InlineKeyboardButton> buttons(InlineKeyboardMarkup keyboard) {
        return keyboard.getKeyboard().stream()
                .flatMap(row -> row.stream())
                .toList();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SenderConfiguration {

        @Bean
        TelegramMessageSender telegramMessageSender() {
            return Mockito.mock(TelegramMessageSender.class);
        }
    }
}
