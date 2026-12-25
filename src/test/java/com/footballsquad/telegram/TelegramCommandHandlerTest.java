package com.footballsquad.telegram;

import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.telegram.internal.TelegramCommandHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TelegramCommandHandlerTest {

    @Mock
    MatchService matchService;

    private static ResourceBundleMessageSource testMessages() {
        var ms = new ResourceBundleMessageSource();
        ms.setBasename("telegram/messages");
        ms.setDefaultEncoding("UTF-8");
        ms.setFallbackToSystemLocale(false);
        return ms;
    }

    private TelegramCommandHandler handler() {
        return new TelegramCommandHandler(matchService, testMessages());
    }

    @Test
    void shouldReplyToStartCommand() {
        var reply = handler().handle("/start", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).containsIgnoringCase("welcome");
    }

    @Test
    void shouldCreateMatchFromCommand() {
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(matchId, LocalDateTime.parse("2026-12-31T20:00"),
                        "Pitch 1", 10, MatchStatus.SCHEDULED, null));

        var reply = handler().handle("/create_match 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains(matchId.toString());
        verify(matchService).create(new CreateMatchCommand(
                LocalDateTime.parse("2026-12-31T20:00"), "Pitch 1", 10));
    }

    @Test
    void shouldStripBotNameSuffixFromCommand() {
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(matchId, LocalDateTime.parse("2026-12-31T20:00"),
                        "Pitch 1", 10, MatchStatus.SCHEDULED, null));

        var reply = handler().handle("/create_match@football_squad_bot 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains(matchId.toString());
        verify(matchService).create(new CreateMatchCommand(
                LocalDateTime.parse("2026-12-31T20:00"), "Pitch 1", 10));
    }

    @Test
    void shouldReplyWithUsageOnInvalidCreateMatchCommand() {
        var reply = handler().handle("/create_match неверный формат", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).containsIgnoringCase("usage");
        verifyNoInteractions(matchService);
    }

    @Test
    void shouldReplyWhenMatchServiceRejectsValidation() {
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenThrow(new IllegalArgumentException("max players must be positive"));

        var reply = handler().handle("/create_match 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains("Не удалось создать матч");
    }

    @Test
    void shouldIgnoreUnknownCommand() {
        assertThat(handler().handle("/unknown", 123L)).isEmpty();
    }
}