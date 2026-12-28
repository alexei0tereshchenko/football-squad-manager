package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.attendance.AttendanceService;
import com.footballsquad.attendance.AttendanceStatus;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import com.footballsquad.telegram.internal.TelegramMatchChatService;
import com.footballsquad.telegram.internal.TelegramMatchNotificationService;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import com.footballsquad.telegram.internal.TelegramPlayerBindingService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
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
    void shouldNotSendPollForCancelledMatch() {
        var match = createMatch();
        matchService.cancel(match.id(), "rain");

        notificationService.sendPoll(match.id(), CHAT_ID, sender);

        verifyNoInteractions(sender);
    }

    @Test
    void shouldReturnNotRegisteredAndNotVoteWhenUnboundUserVotes() {
        var match = createMatch();
        matchChatService.updatePollMessageId(match.id(), POLL_MESSAGE_ID);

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
        matchChatService.updatePollMessageId(match.id(), POLL_MESSAGE_ID);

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
        matchChatService.updatePollMessageId(match.id(), POLL_MESSAGE_ID);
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
        matchChatService.updatePollMessageId(match.id(), POLL_MESSAGE_ID);

        assertThat(notificationService.handleVoteCallback(
                USER_ID, CHAT_ID, match.id(), "GOING")).isNull();
        assertThat(notificationService.handleVoteCallback(
                USER_ID, CHAT_ID, match.id(), "MAYBE")).isNull();

        var attendances = attendanceService.findByMatchId(match.id());
        assertThat(attendances).hasSize(1);
        assertThat(attendances.get(0).playerId()).isEqualTo(playerId);
        assertThat(attendances.get(0).status()).isEqualTo(AttendanceStatus.MAYBE);
        verifyNoInteractions(sender);
    }

    @Test
    void shouldSendReminderWithCurrentCounts() {
        bindingService.registerOrBind(USER_ID, "Ivan", "Petrov");
        var match = createMatch();
        matchChatService.updatePollMessageId(match.id(), POLL_MESSAGE_ID);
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
