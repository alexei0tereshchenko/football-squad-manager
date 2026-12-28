package com.footballsquad.telegram;

import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.player.Player;
import com.footballsquad.player.PlayerService;
import com.footballsquad.telegram.internal.AmbiguousPlayerNameException;
import com.footballsquad.telegram.internal.PlayerAlreadyBoundException;
import com.footballsquad.telegram.internal.TelegramCommandHandler;
import com.footballsquad.telegram.internal.TelegramPlayerBindingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TelegramCommandHandlerTest {

    @Mock
    MatchService matchService;

    @Mock
    PlayerService playerService;

    @Mock
    TelegramPlayerBindingService bindingService;

    private static final String TEST_BOT_USERNAME = "football_squad_bot";

    private TelegramCommandHandler handler() {
        return handler(TEST_BOT_USERNAME);
    }

    private TelegramCommandHandler handler(String botUsername) {
        return new TelegramCommandHandler(
                matchService,
                playerService,
                bindingService,
                TestTelegramMessages.newMessageSource(),
                botUsername);
    }

    private void assertUsageReply(String commandText) {
        var messages = TestTelegramMessages.newMessageSource();
        var reply = new TelegramCommandHandler(
                matchService,
                playerService,
                bindingService,
                messages,
                TEST_BOT_USERNAME).handle(commandText, 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).isEqualTo(
                messages.getMessage("create_match.usage", null, Locale.forLanguageTag("ru")));
        verifyNoInteractions(matchService);
    }

    @Test
    void shouldReplyToStartCommand() {
        var messages = TestTelegramMessages.newMessageSource();
        var reply = new TelegramCommandHandler(
                matchService,
                playerService,
                bindingService,
                messages,
                TEST_BOT_USERNAME).handle("/start", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).isEqualTo(
                messages.getMessage("start.welcome", null, Locale.forLanguageTag("ru")));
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
    void shouldIgnoreCommandAddressedToAnotherBot() {
        var reply = handler().handle("/create_match@other_bot 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isEmpty();
        verifyNoInteractions(matchService);
    }

    @Test
    void shouldAcceptBotNameSuffixCaseInsensitively() {
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(matchId, LocalDateTime.parse("2026-12-31T20:00"),
                        "Pitch 1", 10, MatchStatus.SCHEDULED, null));

        var reply = handler().handle("/create_match@FOOTBALL_SQUAD_BOT 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains(matchId.toString());
        verify(matchService).create(new CreateMatchCommand(
                LocalDateTime.parse("2026-12-31T20:00"), "Pitch 1", 10));
    }

    @Test
    void shouldMatchConfiguredBotUsernameWithLeadingAt() {
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(matchId, LocalDateTime.parse("2026-12-31T20:00"),
                        "Pitch 1", 10, MatchStatus.SCHEDULED, null));

        var reply = handler("@football_squad_bot")
                .handle("/create_match@football_squad_bot 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains(matchId.toString());
        verify(matchService).create(new CreateMatchCommand(
                LocalDateTime.parse("2026-12-31T20:00"), "Pitch 1", 10));
    }

    @Test
    void shouldMatchConfiguredBotUsernameWithSurroundingWhitespace() {
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(matchId, LocalDateTime.parse("2026-12-31T20:00"),
                        "Pitch 1", 10, MatchStatus.SCHEDULED, null));

        var reply = handler("  football_squad_bot  ")
                .handle("/create_match@football_squad_bot 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains(matchId.toString());
        verify(matchService).create(new CreateMatchCommand(
                LocalDateTime.parse("2026-12-31T20:00"), "Pitch 1", 10));
    }

    @Test
    void shouldMatchConfiguredBotUsernameInUppercase() {
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(matchId, LocalDateTime.parse("2026-12-31T20:00"),
                        "Pitch 1", 10, MatchStatus.SCHEDULED, null));

        var reply = handler("FOOTBALL_SQUAD_BOT")
                .handle("/create_match@football_squad_bot 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains(matchId.toString());
        verify(matchService).create(new CreateMatchCommand(
                LocalDateTime.parse("2026-12-31T20:00"), "Pitch 1", 10));
    }

    @Test
    void shouldReturnEmptyForBlankOrNullCommandText() {
        var handler = handler();

        assertThat(handler.handle(null, 123L)).isEmpty();
        assertThat(handler.handle("", 123L)).isEmpty();
        assertThat(handler.handle("   ", 123L)).isEmpty();
        verifyNoInteractions(matchService);
    }

    @Test
    void shouldReplyWithUsageOnWrongArgumentCount() {
        assertUsageReply("/create_match 2026-12-31T20:00 \"Pitch 1\"");
        assertUsageReply("/create_match 2026-12-31T20:00 \"Pitch 1\" 10 extra");
    }

    @Test
    void shouldReplyWithUsageOnUnquotedLocation() {
        assertUsageReply("/create_match 2026-12-31T20:00 Pitch 10");
    }

    @Test
    void shouldReplyWithUsageOnUnclosedQuote() {
        assertUsageReply("/create_match 2026-12-31T20:00 \"Pitch 1 10");
    }

    @Test
    void shouldReplyWithUsageOnTrailingBackslash() {
        assertUsageReply("/create_match 2026-12-31T20:00 \"Pitch 1\\");
    }

    @Test
    void shouldReplyWithUsageOnBlankQuotedLocation() {
        assertUsageReply("/create_match 2026-12-31T20:00 \"   \" 10");
    }

    @Test
    void shouldAcceptEscapedQuoteInLocation() {
        var matchId = UUID.randomUUID();
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenReturn(new Match(matchId, LocalDateTime.parse("2026-12-31T20:00"),
                        "Pitch \"A\"", 10, MatchStatus.SCHEDULED, null));

        var reply = handler().handle("/create_match 2026-12-31T20:00 \"Pitch \\\"A\\\"\" 10", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains(matchId.toString());
        verify(matchService).create(new CreateMatchCommand(
                LocalDateTime.parse("2026-12-31T20:00"), "Pitch \"A\"", 10));
    }

    @Test
    void shouldReplyWithUsageOnZeroPlayers() {
        assertUsageReply("/create_match 2026-12-31T20:00 \"Pitch 1\" 0");
    }

    @Test
    void shouldReplyWithUsageOnNegativePlayers() {
        assertUsageReply("/create_match 2026-12-31T20:00 \"Pitch 1\" -1");
    }

    @Test
    void shouldReplyWithUsageOnNonNumericPlayers() {
        assertUsageReply("/create_match 2026-12-31T20:00 \"Pitch 1\" ten");
    }

    @Test
    void shouldReplyWithUsageOnInvalidIsoDatetime() {
        assertUsageReply("/create_match 2026-13-40T99:99 \"Pitch 1\" 10");
    }

    @Test
    void shouldReplyWhenMatchServiceRejectsValidation() {
        when(matchService.create(any(CreateMatchCommand.class)))
                .thenThrow(new IllegalArgumentException("max players must be positive"));
        var messages = TestTelegramMessages.newMessageSource();

        var reply = new TelegramCommandHandler(
                matchService,
                playerService,
                bindingService,
                messages,
                TEST_BOT_USERNAME)
                .handle("/create_match 2026-12-31T20:00 \"Pitch 1\" 10", 123L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).isEqualTo(messages.getMessage(
                "create_match.failed", null, Locale.forLanguageTag("ru")));
        assertThat(reply.get()).doesNotContain("max players must be positive");
    }

    @Test
    void shouldResolveNonBlankRussianMessagesFromBundle() {
        var messages = TestTelegramMessages.newMessageSource();
        var locale = Locale.forLanguageTag("ru");

        var welcome = messages.getMessage("start.welcome", null, locale);
        var usage = messages.getMessage("create_match.usage", null, locale);
        var failed = messages.getMessage("create_match.failed", null, locale);

        assertThat(welcome).isNotBlank().isNotEqualTo("start.welcome");
        assertThat(usage).isNotBlank().isNotEqualTo("create_match.usage");
        assertThat(failed).isNotBlank().isNotEqualTo("create_match.failed");
    }

    @Test
    void shouldIgnoreUnknownCommand() {
        assertThat(handler().handle("/unknown", 123L)).isEmpty();
    }

    @Test
    void shouldReplyWithRegisterUsageWhenNotBoundAndNoArguments() {
        var messages = TestTelegramMessages.newMessageSource();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.empty());

        var reply = handler().handle("/register", 123L, 42L);

        assertThat(reply).contains(
                messages.getMessage("register.usage", null, Locale.forLanguageTag("ru")));
        verify(bindingService, never()).registerOrBind(anyLong(), any(), any());
        verifyNoInteractions(playerService);
    }

    @Test
    void shouldRegisterNewPlayerFromCommand() {
        var messages = TestTelegramMessages.newMessageSource();
        var playerId = UUID.randomUUID();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.empty());
        when(bindingService.registerOrBind(42L, "Иван", "Иванов")).thenReturn(playerId);

        var reply = handler().handle("/register Иван Иванов", 123L, 42L);

        assertThat(reply).contains(messages.getMessage(
                "register.success", new Object[]{"Иван", "Иванов"}, Locale.forLanguageTag("ru")));
        verify(bindingService).registerOrBind(42L, "Иван", "Иванов");
    }

    @Test
    void shouldReplyAlreadyBoundForRegisterWithoutArguments() {
        var messages = TestTelegramMessages.newMessageSource();
        var playerId = UUID.randomUUID();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.of(playerId));
        when(playerService.findById(playerId))
                .thenReturn(Optional.of(new Player(playerId, "Иван", "Иванов", null)));

        var reply = handler().handle("/register", 123L, 42L);

        assertThat(reply).contains(messages.getMessage(
                "register.already_bound",
                new Object[]{"Иван", "Иванов"},
                Locale.forLanguageTag("ru")));
        verify(bindingService, never()).registerOrBind(anyLong(), any(), any());
    }

    @Test
    void shouldReplyAlreadyBoundWhenBoundAndArgumentsProvided() {
        var messages = TestTelegramMessages.newMessageSource();
        var playerId = UUID.randomUUID();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.of(playerId));
        when(playerService.findById(playerId))
                .thenReturn(Optional.of(new Player(playerId, "Иван", "Иванов", null)));

        var reply = handler().handle("/register Другой Игрок", 123L, 42L);

        assertThat(reply).contains(messages.getMessage(
                "register.already_bound",
                new Object[]{"Иван", "Иванов"},
                Locale.forLanguageTag("ru")));
        verify(bindingService, never()).registerOrBind(anyLong(), any(), any());
    }

    @Test
    void shouldReplyWithUsageWhenRegisterHasWrongArgumentCount() {
        var messages = TestTelegramMessages.newMessageSource();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.empty());
        var expected = messages.getMessage("register.usage", null, Locale.forLanguageTag("ru"));

        assertThat(handler().handle("/register Одноимённый", 123L, 42L)).contains(expected);
        assertThat(handler().handle("/register Иван Иванович Иванов", 123L, 42L)).contains(expected);
    }

    @Test
    void shouldReplyAmbiguousErrorWhenMultiplePlayersMatch() {
        var messages = TestTelegramMessages.newMessageSource();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.empty());
        when(bindingService.registerOrBind(42L, "Иван", "Иванов"))
                .thenThrow(new AmbiguousPlayerNameException("Иван", "Иванов", 3));

        var reply = handler().handle("/register Иван Иванов", 123L, 42L);

        assertThat(reply).contains(messages.getMessage(
                "register.ambiguous", new Object[]{3}, Locale.forLanguageTag("ru")));
    }

    @Test
    void shouldReplyPlayerAlreadyBoundWhenBindingServiceReportsConflict() {
        var messages = TestTelegramMessages.newMessageSource();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.empty());
        when(bindingService.registerOrBind(42L, "Иван", "Иванов"))
                .thenThrow(new PlayerAlreadyBoundException(UUID.randomUUID(), 42L));

        var reply = handler().handle("/register Иван Иванов", 123L, 42L);

        assertThat(reply).contains(messages.getMessage(
                "register.player_already_bound", null, Locale.forLanguageTag("ru")));
    }

    @Test
    void shouldReplyFailedErrorWhenBindingServiceFailsWithUnexpectedException() {
        var messages = TestTelegramMessages.newMessageSource();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.empty());
        when(bindingService.registerOrBind(42L, "Иван", "Иванов"))
                .thenThrow(new RuntimeException("boom"));

        var reply = handler().handle("/register Иван Иванов", 123L, 42L);

        assertThat(reply).contains(
                messages.getMessage("register.failed", null, Locale.forLanguageTag("ru")));
    }

    @Test
    void shouldAcceptRegisterCommandWithBotSuffix() {
        var messages = TestTelegramMessages.newMessageSource();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.empty());
        when(bindingService.registerOrBind(42L, "Иван", "Иванов"))
                .thenReturn(UUID.randomUUID());

        var reply = handler().handle("/register@football_squad_bot Иван Иванов", 123L, 42L);

        assertThat(reply).contains(messages.getMessage(
                "register.success", new Object[]{"Иван", "Иванов"}, Locale.forLanguageTag("ru")));
    }

    @Test
    void shouldReplyWhoamiWhenBound() {
        var messages = TestTelegramMessages.newMessageSource();
        var playerId = UUID.randomUUID();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.of(playerId));
        when(playerService.findById(playerId))
                .thenReturn(Optional.of(new Player(playerId, "Иван", "Иванов", null)));

        var reply = handler().handle("/whoami", 123L, 42L);

        assertThat(reply).contains(messages.getMessage(
                "whoami.bound", new Object[]{"Иван", "Иванов"}, Locale.forLanguageTag("ru")));
    }

    @Test
    void shouldReplyWhoamiWhenNotBound() {
        var messages = TestTelegramMessages.newMessageSource();
        when(bindingService.findPlayerId(42L)).thenReturn(Optional.empty());

        var reply = handler().handle("/whoami", 123L, 42L);

        assertThat(reply).contains(
                messages.getMessage("whoami.not_bound", null, Locale.forLanguageTag("ru")));
        verifyNoInteractions(playerService);
    }
}
