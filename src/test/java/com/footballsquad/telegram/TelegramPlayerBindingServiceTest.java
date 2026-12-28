package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.player.CreatePlayerCommand;
import com.footballsquad.player.Player;
import com.footballsquad.player.PlayerService;
import com.footballsquad.telegram.internal.AmbiguousPlayerNameException;
import com.footballsquad.telegram.internal.PlayerAlreadyBoundException;
import com.footballsquad.telegram.internal.TelegramPlayerBindingEntity;
import com.footballsquad.telegram.internal.TelegramPlayerBindingRepository;
import com.footballsquad.telegram.internal.TelegramPlayerBindingService;
import com.footballsquad.telegram.internal.TelegramStatePersistenceException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
class TelegramPlayerBindingServiceTest {

    @Autowired
    TelegramPlayerBindingService bindingService;

    @Autowired
    PlayerService playerService;

    @Test
    void shouldCreatePlayerAndBindWhenNameIsUnknown() {
        var playerId = bindingService.registerOrBind(1001L, "Ivan", "Petrov");

        var players = playerService.findAllByFullName("Ivan", "Petrov");
        assertThat(players).hasSize(1);
        assertThat(players.get(0).id()).isEqualTo(playerId);
        assertThat(bindingService.findPlayerId(1001L)).contains(playerId);
        assertThat(bindingService.findTelegramUserId(playerId)).contains(1001L);
    }

    @Test
    void shouldBindExistingPlayerWithoutCreatingAnother() {
        var existing = playerService.create(new CreatePlayerCommand("Erling", "Haaland", null));

        var playerId = bindingService.registerOrBind(1001L, "Erling", "Haaland");

        assertThat(playerId).isEqualTo(existing.id());
        assertThat(playerService.findAllByFullName("Erling", "Haaland"))
                .extracting(player -> player.id())
                .containsExactly(existing.id());
        assertThat(bindingService.findPlayerId(1001L)).contains(existing.id());
    }

    @Test
    void shouldReturnExistingBindingWhenRegisteredTwiceForSameUser() {
        var firstPlayerId = bindingService.registerOrBind(1001L, "Ivan", "Petrov");

        var secondPlayerId = bindingService.registerOrBind(1001L, "Other", "Name");

        assertThat(secondPlayerId).isEqualTo(firstPlayerId);
        assertThat(playerService.findAllByFullName("Ivan", "Petrov"))
                .extracting(player -> player.id())
                .containsExactly(firstPlayerId);
        assertThat(playerService.findAllByFullName("Other", "Name")).isEmpty();
    }

    @Test
    void shouldReturnSamePlayerWhenSameUserAndNameRegisteredSequentially() {
        var firstPlayerId = bindingService.registerOrBind(1001L, "Ivan", "Petrov");

        var secondPlayerId = bindingService.registerOrBind(1001L, "  ivan  ", "  PETROV  ");

        assertThat(secondPlayerId).isEqualTo(firstPlayerId);
        assertThat(playerService.findAllByFullName("Ivan", "Petrov"))
                .extracting(player -> player.id())
                .containsExactly(firstPlayerId);
    }

    @Test
    void shouldThrowAmbiguousPlayerNameExceptionWhenSeveralPlayersMatch() {
        playerService.create(new CreatePlayerCommand("Ivan", "Petrov", null));
        playerService.create(new CreatePlayerCommand("Ivan", "Petrov", null));

        assertThatThrownBy(() -> bindingService.registerOrBind(1001L, "Ivan", "Petrov"))
                .isInstanceOf(AmbiguousPlayerNameException.class)
                .satisfies(exception -> {
                    var ambiguous = (AmbiguousPlayerNameException) exception;
                    assertThat(ambiguous.firstName()).isEqualTo("Ivan");
                    assertThat(ambiguous.lastName()).isEqualTo("Petrov");
                    assertThat(ambiguous.count()).isEqualTo(2);
                });
        assertThat(bindingService.findPlayerId(1001L)).isEmpty();
    }

    @Test
    void shouldAllowOnlyOneTelegramUserToBindSamePlayerUnderConcurrency() throws Exception {
        var existing = playerService.create(new CreatePlayerCommand("Erling", "Haaland", null));
        var ready = new CountDownLatch(2);

        UUID successPlayerId = null;
        long successfulUserId = 0;
        Throwable failure = null;

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                ready.countDown();
                ready.await(5, TimeUnit.SECONDS);
                return bindingService.registerOrBind(1001L, "Erling", "Haaland");
            });
            var second = executor.submit(() -> {
                ready.countDown();
                ready.await(5, TimeUnit.SECONDS);
                return bindingService.registerOrBind(1002L, "Erling", "Haaland");
            });

            for (var future : List.of(first, second)) {
                try {
                    successPlayerId = future.get(10, TimeUnit.SECONDS);
                    successfulUserId = future == first ? 1001L : 1002L;
                } catch (ExecutionException exception) {
                    failure = exception.getCause();
                }
            }
        }

        assertThat(successPlayerId).isEqualTo(existing.id());
        assertThat(failure).isNotNull();
        assertThat(failure)
                .isInstanceOf(PlayerAlreadyBoundException.class)
                .isNotInstanceOfAny(
                        DataIntegrityViolationException.class,
                        TelegramStatePersistenceException.class);
        assertThat(bindingService.findTelegramUserId(existing.id())).contains(successfulUserId);
        var loserUserId = successfulUserId == 1001L ? 1002L : 1001L;
        assertThat(bindingService.findPlayerId(loserUserId)).isEmpty();
    }

    @Test
    void shouldCreateSinglePlayerWhenDifferentUsersRegisterUnknownNameConcurrently()
            throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        UUID successPlayerId = null;
        long successfulUserId = 0;
        Throwable failure = null;
        try {
            var first = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return bindingService.registerOrBind(1001L, "Ivan", "Petrov");
            });
            var second = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return bindingService.registerOrBind(1002L, "Ivan", "Petrov");
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (var future : List.of(first, second)) {
                try {
                    successPlayerId = future.get(10, TimeUnit.SECONDS);
                    successfulUserId = future == first ? 1001L : 1002L;
                } catch (ExecutionException exception) {
                    failure = exception.getCause();
                }
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(failure).isNotNull();
        assertThat(failure)
                .isInstanceOf(PlayerAlreadyBoundException.class)
                .isNotInstanceOfAny(
                        DataIntegrityViolationException.class,
                        TelegramStatePersistenceException.class);
        var players = playerService.findAllByFullName("Ivan", "Petrov");
        assertThat(players).hasSize(1);
        assertThat(players.get(0).id()).isEqualTo(successPlayerId);
        assertThat(bindingService.findPlayerId(successfulUserId)).contains(successPlayerId);
        var loserUserId = successfulUserId == 1001L ? 1002L : 1001L;
        assertThat(bindingService.findPlayerId(loserUserId)).isEmpty();
    }

    @Test
    void shouldReturnSamePlayerWhenSameUserRegistersUnknownNameConcurrently() throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        UUID firstPlayerId;
        UUID secondPlayerId;
        try {
            var first = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return bindingService.registerOrBind(1001L, "Ivan", "Petrov");
            });
            var second = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return bindingService.registerOrBind(1001L, "Ivan", "Petrov");
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            firstPlayerId = first.get(10, TimeUnit.SECONDS);
            secondPlayerId = second.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(firstPlayerId).isEqualTo(secondPlayerId);
        assertThat(playerService.findAllByFullName("Ivan", "Petrov"))
                .extracting(player -> player.id())
                .containsExactly(firstPlayerId);
        assertThat(bindingService.findPlayerId(1001L)).contains(firstPlayerId);
    }

    @Test
    void shouldReturnExistingBindingWhenPrimaryKeyConflictIsFoundOnConstraintName() {
        var repository = mock(TelegramPlayerBindingRepository.class);
        var playerService = mock(PlayerService.class);
        var clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC);
        var service = new TelegramPlayerBindingService(
                repository, playerService, mockJdbcClient(), clock);
        var playerId = UUID.randomUUID();
        var existing = TelegramPlayerBindingEntity.create(1001L, playerId, clock.instant());
        when(repository.findById(1001L))
                .thenReturn(Optional.empty(), Optional.empty(), Optional.of(existing));
        when(playerService.findAllByFullName("Ivan", "Petrov"))
                .thenReturn(List.of(new Player(playerId, "Ivan", "Petrov", null)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new ConstraintViolationException(
                        "could not execute statement",
                        new SQLException("duplicate key value violates unique constraint", "23505"),
                        "telegram_player_bindings_pkey"));
        when(repository.saveAndFlush(any())).thenThrow(failure);

        var result = service.registerOrBind(1001L, "Ivan", "Petrov");

        assertThat(result).isEqualTo(playerId);
    }

    @Test
    void shouldWrapPrimaryKeyConflictWhenBindingStillCannotBeFound() {
        var repository = mock(TelegramPlayerBindingRepository.class);
        var playerService = mock(PlayerService.class);
        var clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC);
        var service = new TelegramPlayerBindingService(
                repository, playerService, mockJdbcClient(), clock);
        var playerId = UUID.randomUUID();
        when(repository.findById(1001L)).thenReturn(Optional.empty());
        when(playerService.findAllByFullName("Ivan", "Petrov"))
                .thenReturn(List.of(new Player(playerId, "Ivan", "Petrov", null)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new ConstraintViolationException(
                        "could not execute statement",
                        new SQLException("duplicate key value violates unique constraint", "23505"),
                        "telegram_player_bindings_pkey"));
        when(repository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.registerOrBind(1001L, "Ivan", "Petrov"))
                .isInstanceOf(TelegramStatePersistenceException.class)
                .isNotInstanceOf(DataIntegrityViolationException.class)
                .hasCause(failure);
    }

    @Test
    void shouldThrowPlayerAlreadyBoundWhenPlayerConstraintViolationIsDetected() {
        var repository = mock(TelegramPlayerBindingRepository.class);
        var playerService = mock(PlayerService.class);
        var clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC);
        var service = new TelegramPlayerBindingService(
                repository, playerService, mockJdbcClient(), clock);
        var playerId = UUID.randomUUID();
        when(repository.findById(1001L)).thenReturn(Optional.empty());
        when(playerService.findAllByFullName("Ivan", "Petrov"))
                .thenReturn(List.of(new Player(playerId, "Ivan", "Petrov", null)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new ConstraintViolationException(
                        "could not execute statement",
                        new SQLException("duplicate key value violates unique constraint", "23505"),
                        "uq_telegram_player_bindings_player"));
        when(repository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.registerOrBind(1001L, "Ivan", "Petrov"))
                .isInstanceOf(PlayerAlreadyBoundException.class)
                .isNotInstanceOf(DataIntegrityViolationException.class)
                .satisfies(exception -> {
                    var alreadyBound = (PlayerAlreadyBoundException) exception;
                    assertThat(alreadyBound.playerId()).isEqualTo(playerId);
                    assertThat(alreadyBound.telegramUserId()).isEqualTo(1001L);
                });
    }

    @Test
    void shouldDetectPrimaryKeyConflictFromSqlStateAndConstraintMessage() {
        var repository = mock(TelegramPlayerBindingRepository.class);
        var playerService = mock(PlayerService.class);
        var clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC);
        var service = new TelegramPlayerBindingService(
                repository, playerService, mockJdbcClient(), clock);
        var playerId = UUID.randomUUID();
        var existing = TelegramPlayerBindingEntity.create(1001L, playerId, clock.instant());
        when(repository.findById(1001L))
                .thenReturn(Optional.empty(), Optional.empty(), Optional.of(existing));
        when(playerService.findAllByFullName("Ivan", "Petrov"))
                .thenReturn(List.of(new Player(playerId, "Ivan", "Petrov", null)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new SQLException(
                        "ERROR: duplicate key value violates unique constraint "
                                + "\"telegram_player_bindings_pkey\"",
                        "23505"));
        when(repository.saveAndFlush(any())).thenThrow(failure);

        var result = service.registerOrBind(1001L, "Ivan", "Petrov");

        assertThat(result).isEqualTo(playerId);
    }

    @Test
    void shouldWrapUnexpectedBindingConstraintViolation() {
        var repository = mock(TelegramPlayerBindingRepository.class);
        var playerService = mock(PlayerService.class);
        var clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC);
        var service = new TelegramPlayerBindingService(
                repository, playerService, mockJdbcClient(), clock);
        var playerId = UUID.randomUUID();
        when(repository.findById(1001L)).thenReturn(Optional.empty());
        when(playerService.findAllByFullName("Ivan", "Petrov"))
                .thenReturn(List.of(new Player(playerId, "Ivan", "Petrov", null)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new ConstraintViolationException(
                        "could not execute statement",
                        new SQLException("duplicate key value violates unique constraint", "23505"),
                        "some_other_constraint"));
        when(repository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.registerOrBind(1001L, "Ivan", "Petrov"))
                .isInstanceOf(TelegramStatePersistenceException.class)
                .isNotInstanceOf(PlayerAlreadyBoundException.class)
                .hasCause(failure);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static JdbcClient mockJdbcClient() {
        var jdbcClient = mock(JdbcClient.class);
        var statement = mock(JdbcClient.StatementSpec.class);
        var query = mock(JdbcClient.MappedQuerySpec.class);
        when(jdbcClient.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        when(statement.query(any(RowMapper.class))).thenReturn(query);
        when(query.list()).thenReturn(List.of(1));
        return jdbcClient;
    }
}
