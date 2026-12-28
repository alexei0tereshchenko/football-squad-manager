package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.player.CreatePlayerCommand;
import com.footballsquad.player.PlayerService;
import com.footballsquad.telegram.internal.AmbiguousPlayerNameException;
import com.footballsquad.telegram.internal.PlayerAlreadyBoundException;
import com.footballsquad.telegram.internal.TelegramPlayerBindingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
                        org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(bindingService.findTelegramUserId(existing.id())).contains(successfulUserId);
        var loserUserId = successfulUserId == 1001L ? 1002L : 1001L;
        assertThat(bindingService.findPlayerId(loserUserId)).isEmpty();
    }
}
