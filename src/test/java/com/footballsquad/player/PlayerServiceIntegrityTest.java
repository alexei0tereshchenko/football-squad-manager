package com.footballsquad.player;

import com.footballsquad.player.internal.PlayerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlayerServiceIntegrityTest {

    private PlayerRepository playerRepository;
    private ApplicationEventPublisher eventPublisher;
    private PlayerService playerService;

    @BeforeEach
    void setUp() {
        playerRepository = mock(PlayerRepository.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        playerService = new PlayerService(playerRepository, eventPublisher);
    }

    @Test
    void shouldTranslateTelegramUniqueConstraintViolationFromSave() {
        when(playerRepository.save(any())).thenThrow(new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException(
                        "ERROR: duplicate key value violates unique constraint \"idx_players_telegram_username\"")));

        assertThatThrownBy(() -> playerService.create(
                new CreatePlayerCommand("Erling", "Haaland", "@Haaland9")))
                .isInstanceOf(DuplicateTelegramUsernameException.class)
                .hasCauseInstanceOf(DataIntegrityViolationException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void shouldTranslateTelegramUniqueConstraintViolationFromFlush() {
        doThrow(new DataIntegrityViolationException(
                "duplicate key value violates unique constraint \"idx_players_telegram_username\""))
                .when(playerRepository).flush();

        assertThatThrownBy(() -> playerService.create(
                new CreatePlayerCommand("Erling", "Haaland", "@Haaland9")))
                .isInstanceOf(DuplicateTelegramUsernameException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void shouldNotMaskNonTelegramIntegrityViolation() {
        var violation = new DataIntegrityViolationException(
                "null value in column \"first_name\" violates not-null constraint");
        when(playerRepository.save(any())).thenThrow(violation);

        assertThatThrownBy(() -> playerService.create(
                new CreatePlayerCommand("Erling", "Haaland", "@Haaland9")))
                .isSameAs(violation);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void shouldNotTranslateNonUniqueTelegramValidationFailure() {
        var violation = new DataIntegrityViolationException(
                "value too long for type character varying(255) in column telegram_username");
        when(playerRepository.save(any())).thenThrow(violation);

        assertThatThrownBy(() -> playerService.create(
                new CreatePlayerCommand("Erling", "Haaland", "@Haaland9")))
                .isSameAs(violation);
        verifyNoInteractions(eventPublisher);
    }
}
