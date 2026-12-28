package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.telegram.internal.TelegramMatchChatEntity;
import com.footballsquad.telegram.internal.TelegramMatchChatService;
import com.footballsquad.telegram.internal.TelegramMatchNotificationService;
import com.footballsquad.telegram.internal.TelegramMatchReminderScheduler;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.modulith.test.ApplicationModuleTest;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
class TelegramMatchReminderSchedulerTest {

    private static final long CHAT_ID = -100123L;
    private static final long FAILING_CHAT_ID = -100456L;
    private static final Instant INITIAL_INSTANT = Instant.parse("2026-12-28T10:00:00Z");
    private static final ZoneOffset ZONE = ZoneOffset.UTC;
    private static final Locale LOCALE = Locale.forLanguageTag("ru");

    @Autowired
    MatchService matchService;

    @Autowired
    TelegramMatchChatService matchChatService;

    @Autowired
    TelegramMatchNotificationService notificationService;

    private MutableClock clock;
    private TelegramMessageSender sender;
    private TelegramMatchReminderScheduler scheduler;
    private final ResourceBundleMessageSource messages = TestTelegramMessages.newMessageSource();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        clock = new MutableClock(INITIAL_INSTANT, ZONE);
        sender = mock(TelegramMessageSender.class);
        ObjectProvider<TelegramMessageSender> senderProvider = mock(ObjectProvider.class);
        when(senderProvider.getIfAvailable()).thenReturn(sender);
        scheduler = new TelegramMatchReminderScheduler(
                matchChatService,
                matchService,
                notificationService,
                senderProvider,
                clock);
    }

    @Test
    void shouldSendReminderAndMarkSentWhenMatchStartsWithinOneHour() {
        var match = createScheduledMatch(Duration.ofMinutes(30), CHAT_ID);

        scheduler.checkReminders();

        var textCaptor = ArgumentCaptor.forClass(String.class);
        verify(sender).sendMessage(eq(CHAT_ID), textCaptor.capture(), isNull());
        assertThat(textCaptor.getValue()).isEqualTo(
                msg("poll.reminder", "28.12 10:30", "0", "0", "0"));
        assertThat(textCaptor.getValue())
                .contains("\u2705")
                .contains("\uD83E\uDD14")
                .contains("\u274C");
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNotNull();
    }

    @Test
    void shouldWaitUntilWithinOneHourAndThenSendReminder() {
        var match = createScheduledMatch(Duration.ofHours(2), CHAT_ID);

        scheduler.checkReminders();

        verifyNoInteractions(sender);
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNull();

        clock.advance(Duration.ofMinutes(90));
        scheduler.checkReminders();

        verify(sender, times(1)).sendMessage(eq(CHAT_ID), anyString(), isNull());
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNotNull();
    }

    @Test
    void shouldSkipMatchWhoseReminderWasAlreadySent() {
        var match = createScheduledMatch(Duration.ofMinutes(30), CHAT_ID);
        matchChatService.markReminderSent(match.id());

        scheduler.checkReminders();

        verifyNoInteractions(sender);
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNotNull();
    }

    @Test
    void shouldSkipCancelledMatch() {
        var match = createScheduledMatch(Duration.ofMinutes(30), CHAT_ID);
        matchService.cancel(match.id(), "rain");

        scheduler.checkReminders();

        verifyNoInteractions(sender);
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNull();
    }

    @Test
    void shouldSkipMatchThatAlreadyStarted() {
        var match = createScheduledMatch(Duration.ofMinutes(-5), CHAT_ID);

        scheduler.checkReminders();

        verifyNoInteractions(sender);
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNull();
    }

    @Test
    void shouldContinueOtherRowsWhenSendFailsAndNotMarkFailedMatchSent() {
        var failingMatch = createScheduledMatch(Duration.ofMinutes(30), FAILING_CHAT_ID);
        var successfulMatch = createScheduledMatch(Duration.ofMinutes(45), CHAT_ID);
        doThrow(new RuntimeException("send failed"))
                .when(sender).sendMessage(eq(FAILING_CHAT_ID), anyString(), isNull());

        assertThatCode(scheduler::checkReminders).doesNotThrowAnyException();

        verify(sender).sendMessage(eq(FAILING_CHAT_ID), anyString(), isNull());
        verify(sender).sendMessage(eq(CHAT_ID), anyString(), isNull());
        assertThat(matchChatService.findByMatchId(failingMatch.id()).orElseThrow().getReminderSentAt())
                .isNull();
        assertThat(matchChatService.findByMatchId(successfulMatch.id()).orElseThrow().getReminderSentAt())
                .isNotNull();
    }

    @Test
    void shouldSendOnlyOneReminderAcrossConsecutiveTicks() {
        var match = createScheduledMatch(Duration.ofMinutes(30), CHAT_ID);

        scheduler.checkReminders();
        scheduler.checkReminders();

        verify(sender, times(1)).sendMessage(eq(CHAT_ID), anyString(), isNull());
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNotNull();
    }

    @Test
    void shouldSendOnlyOnceWhenConcurrentChecksOverlap() throws Exception {
        var match = createScheduledMatch(Duration.ofMinutes(30), CHAT_ID);
        var sendStarted = new CountDownLatch(1);
        var allowSendToFinish = new CountDownLatch(1);
        doAnswer(invocation -> {
            sendStarted.countDown();
            assertThat(allowSendToFinish.await(5, TimeUnit.SECONDS)).isTrue();
            return 1;
        }).when(sender).sendMessage(eq(CHAT_ID), anyString(), isNull());

        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> {
                scheduler.checkReminders();
                return null;
            });
            assertThat(sendStarted.await(5, TimeUnit.SECONDS)).isTrue();
            var second = executor.submit(() -> {
                scheduler.checkReminders();
                return null;
            });
            second.get(10, TimeUnit.SECONDS);
            allowSendToFinish.countDown();
            first.get(10, TimeUnit.SECONDS);
        } finally {
            allowSendToFinish.countDown();
            executor.shutdownNow();
        }

        verify(sender, times(1)).sendMessage(eq(CHAT_ID), anyString(), isNull());
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNotNull();
    }

    @Test
    void shouldReleaseClaimWhenSendFailsAndRetryOnNextTick() {
        var match = createScheduledMatch(Duration.ofMinutes(30), CHAT_ID);
        when(sender.sendMessage(eq(CHAT_ID), anyString(), isNull()))
                .thenThrow(new RuntimeException("send failed"))
                .thenReturn(1);

        assertThatCode(scheduler::checkReminders).doesNotThrowAnyException();

        verify(sender, times(1)).sendMessage(eq(CHAT_ID), anyString(), isNull());
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNull();

        assertThatCode(scheduler::checkReminders).doesNotThrowAnyException();

        verify(sender, times(2)).sendMessage(eq(CHAT_ID), anyString(), isNull());
        assertThat(matchChatService.findByMatchId(match.id()).orElseThrow().getReminderSentAt())
                .isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldNotSendWhenReminderClaimFails() {
        var localChatService = mock(TelegramMatchChatService.class);
        var localMatchService = mock(MatchService.class);
        var localNotificationService = mock(TelegramMatchNotificationService.class);
        var localSender = mock(TelegramMessageSender.class);
        ObjectProvider<TelegramMessageSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(localSender);
        var matchId = UUID.randomUUID();
        var match = new Match(
                matchId,
                LocalDateTime.now(clock).plusMinutes(30),
                "Поле 1",
                10,
                MatchStatus.SCHEDULED,
                null);
        var row = mock(TelegramMatchChatEntity.class);
        when(row.getMatchId()).thenReturn(matchId);
        when(row.getReminderSentAt()).thenReturn(null);
        when(localChatService.findPendingReminders()).thenReturn(List.of(row));
        when(localMatchService.findById(matchId)).thenReturn(Optional.of(match));
        when(localChatService.tryClaimReminder(matchId)).thenReturn(false);
        var localScheduler = new TelegramMatchReminderScheduler(
                localChatService, localMatchService, localNotificationService, provider, clock);

        localScheduler.checkReminders();

        verify(localChatService).tryClaimReminder(matchId);
        verify(localChatService, never()).releaseReminderClaim(matchId);
        verifyNoInteractions(localNotificationService);
        verifyNoInteractions(localSender);
    }

    private Match createScheduledMatch(Duration offset, long chatId) {
        var match = matchService.create(new CreateMatchCommand(
                LocalDateTime.now(clock).plus(offset),
                "Поле 1",
                10));
        matchChatService.record(match.id(), chatId);
        return match;
    }

    private String msg(String key, Object... args) {
        return messages.getMessage(key, args, LOCALE);
    }
}
