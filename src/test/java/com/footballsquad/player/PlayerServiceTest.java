package com.footballsquad.player;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.player.internal.PlayerRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@RecordApplicationEvents
class PlayerServiceTest {

    @Autowired
    PlayerService playerService;

    @Autowired
    PlayerRepository playerRepository;

    @Autowired
    ApplicationEvents events;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Test
    void shouldCreatePlayerAndPublishEventAfterCommit(Scenario scenario) {
        var command = new CreatePlayerCommand("  Erling ", " Haaland  ", "@Haaland9");
        var created = new AtomicReference<Player>();

        scenario.stimulate(() -> created.set(playerService.create(command)))
                .andWaitForEventOfType(PlayerCreatedEvent.class)
                .matching(event -> event.playerId().equals(created.get().id())
                        && event.firstName().equals("Erling")
                        && event.lastName().equals("Haaland")
                        && event.telegramUsername().equals("haaland9"))
                .toArrive();

        assertThat(created.get().firstName()).isEqualTo("Erling");
        assertThat(created.get().lastName()).isEqualTo("Haaland");
        assertThat(created.get().telegramUsername()).isEqualTo("haaland9");
        var saved = playerRepository.findById(created.get().id());
        assertThat(saved).isPresent();
        assertThat(saved.get().getTelegramUsername()).isEqualTo("haaland9");
    }

    @Test
    void shouldCreatePlayerWithoutTelegramAndPublishEventAfterCommit(Scenario scenario) {
        var created = new AtomicReference<Player>();

        scenario.stimulate(() -> created.set(playerService.create(
                        new CreatePlayerCommand("Erling", "Haaland", null))))
                .andWaitForEventOfType(PlayerCreatedEvent.class)
                .matching(event -> event.playerId().equals(created.get().id())
                        && event.firstName().equals("Erling")
                        && event.lastName().equals("Haaland")
                        && event.telegramUsername() == null)
                .toArrive();

        assertThat(created.get().telegramUsername()).isNull();
        var saved = playerRepository.findById(created.get().id());
        assertThat(saved).isPresent();
        assertThat(saved.get().getTelegramUsername()).isNull();
    }

    @Test
    void shouldRejectDuplicateTelegramWithoutPersistingOrPublishingEvent() {
        var first = playerService.create(new CreatePlayerCommand("Erling", "Haaland", "@unique_haaland"));
        var countBefore = playerRepository.count();
        var eventsBefore = events.stream(PlayerCreatedEvent.class).count();

        assertThatThrownBy(() -> playerService.create(
                new CreatePlayerCommand("Other", "Player", " @UNIQUE_HAALAND ")))
                .isInstanceOf(DuplicateTelegramUsernameException.class);

        assertThat(playerRepository.count()).isEqualTo(countBefore);
        assertThat(playerRepository.findById(first.id())).isPresent();
        assertThat(events.stream(PlayerCreatedEvent.class)).hasSize((int) eventsBefore);
    }

    @Test
    void shouldNotPersistOrPublishEventWhenTransactionRollsBack() {
        var username = "rollback_user";

        transactionTemplate.executeWithoutResult(status -> {
            playerService.create(new CreatePlayerCommand("Erling", "Haaland", "@" + username));
            status.setRollbackOnly();
        });

        assertThat(playerRepository.existsByTelegramUsername(username)).isFalse();
        assertThat(events.stream(PlayerCreatedEvent.class)).isEmpty();
    }

    @Test
    void shouldFindPlayersByFullNameCaseInsensitivelyAndTrimmed() {
        var created = playerService.create(new CreatePlayerCommand("Erling", "Haaland", null));

        assertThat(playerService.findAllByFullName("Erling", "Haaland"))
                .extracting(Player::id)
                .containsExactly(created.id());
        assertThat(playerService.findAllByFullName("  erling  ", "  HAALAND  "))
                .extracting(Player::id)
                .containsExactly(created.id());
    }

    @Test
    void shouldReturnEmptyListWhenNoPlayersMatchFullName() {
        playerService.create(new CreatePlayerCommand("Erling", "Haaland", null));

        assertThat(playerService.findAllByFullName("Erling", "Unknown")).isEmpty();
        assertThat(playerService.findAllByFullName("Unknown", "Haaland")).isEmpty();
        assertThat(playerService.findAllByFullName("Unknown", "Player")).isEmpty();
    }

    @Test
    void shouldFindByIdAndReturnEmptyForUnknownPlayer() {
        var created = playerService.create(new CreatePlayerCommand("Erling", "Haaland", null));

        assertThat(playerService.findById(created.id()))
                .contains(created);
        assertThat(playerService.findById(java.util.UUID.randomUUID())).isEmpty();
    }
}
