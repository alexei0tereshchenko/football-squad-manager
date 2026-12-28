package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.telegram.internal.TelegramCommandHandler;
import com.footballsquad.telegram.internal.TelegramMatchChatService;
import com.footballsquad.telegram.internal.TelegramMatchNotificationService;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import com.footballsquad.telegram.internal.TelegramWizard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.TestPropertySource;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = {
        "telegram.bot.enabled=false",
        "telegram.bot.token=test-token",
        "telegram.bot.username=test_bot"
})
class TelegramModuleTest {

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-26T10:00:00Z"), ZoneOffset.UTC);

    @Autowired
    TelegramCommandHandler handler;

    @Autowired
    MatchService matchService;

    @Autowired
    TelegramMatchChatService matchChatService;

    @Autowired
    TelegramMatchNotificationService notificationService;

    @Autowired
    @Qualifier("telegramMessageSource")
    MessageSource messageSource;

    @Test
    void shouldReplyToStartCommand() {
        var reply = handler.handle("/start", 1L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).isNotBlank();
    }

    @Test
    void shouldIgnoreUnknownCommand() {
        assertThat(handler.handle("/unknown", 1L)).isEmpty();
    }

    @Test
    void shouldCreateAndPersistMatchFromTelegramCommand() {
        var reply = handler.handle("/create_match 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isPresent();
        var matcher = UUID_PATTERN.matcher(reply.get());
        assertThat(matcher.find()).isTrue();
        var matchId = UUID.fromString(matcher.group());

        var saved = matchService.findById(matchId);
        assertThat(saved).isPresent();
        var match = saved.get();
        assertThat(match.id()).isEqualTo(matchId);
        assertThat(match.status()).isEqualTo(MatchStatus.SCHEDULED);
        assertThat(match.location()).isEqualTo("Pitch 1");
        assertThat(match.maxPlayers()).isEqualTo(10);
        assertThat(match.scheduledAt()).isEqualTo(LocalDateTime.parse("2026-12-31T20:00"));
    }

    @Test
    void shouldCreateAndPersistMatchFromWizard() {
        var sender = new RecordingSender();
        var today = LocalDate.now(CLOCK);
        var wizard = new TelegramWizard(
                matchService, matchChatService, notificationService, messageSource, CLOCK);
        wizard.start(42L, 123L, 42, sender);
        wizard.handleCallback(42L, 123L, "wizard:date:" + today, sender);
        wizard.handleCallback(42L, 123L, "wizard:time:20:00", sender);
        wizard.handleText(42L, 123L, "Pitch 1", sender);
        wizard.handleText(42L, 123L, "10", sender);
        wizard.handleCallback(42L, 123L, "wizard:confirm", sender);

        var matcher = UUID_PATTERN.matcher(sender.lastEditedText());
        assertThat(matcher.find()).isTrue();
        var matchId = UUID.fromString(matcher.group());
        var saved = matchService.findById(matchId);
        assertThat(saved).isPresent();
        var match = saved.get();
        assertThat(match.scheduledAt()).isEqualTo(LocalDateTime.of(today, LocalTime.of(20, 0)));
        assertThat(match.location()).isEqualTo("Pitch 1");
        assertThat(match.maxPlayers()).isEqualTo(10);
        assertThat(matchChatService.findChatId(matchId)).contains(123L);
    }

    private static final class RecordingSender implements TelegramMessageSender {

        private int nextMessageId = 100;
        private String lastEditedText = "";

        @Override
        public int sendMessage(long chatId, String text, ReplyKeyboard replyMarkup) {
            return nextMessageId++;
        }

        @Override
        public int sendForceReply(long chatId, String text, Integer replyToMessageId) {
            return nextMessageId++;
        }

        @Override
        public void editMessageText(
                long chatId, int messageId, String text, InlineKeyboardMarkup replyMarkup) {
            lastEditedText = text;
        }

        @Override
        public void deleteMessage(long chatId, int messageId) {
        }

        @Override
        public void answerCallbackQuery(String callbackQueryId, String text) {
        }

        private String lastEditedText() {
            return lastEditedText;
        }
    }
}
