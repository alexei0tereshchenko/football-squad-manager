package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.telegram.internal.TelegramCommandHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;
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

    @Autowired
    TelegramCommandHandler handler;

    @Autowired
    MatchService matchService;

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
}
