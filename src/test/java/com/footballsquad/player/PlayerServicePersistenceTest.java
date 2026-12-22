package com.footballsquad.player;

import com.footballsquad.player.internal.PlayerRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ApplicationModuleTest
@Testcontainers
class PlayerServicePersistenceTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    PlayerService playerService;

    @Autowired
    PlayerRepository playerRepository;

    @Test
    void shouldPersistPlayer() {
        var player = playerService.create(new CreatePlayerCommand("  Erling ", "Haaland ", "@Haaland9"));

        var saved = playerRepository.findById(player.id());

        assertThat(saved).isPresent();
        assertThat(saved.get().getFirstName()).isEqualTo("Erling");
        assertThat(saved.get().getLastName()).isEqualTo("Haaland");
        assertThat(saved.get().getTelegramUsername()).isEqualTo("haaland9");
    }

    @Test
    void shouldRejectDuplicateTelegramUsername() {
        var countBefore = playerRepository.count();
        playerService.create(new CreatePlayerCommand("Erling", "Haaland", "@unique_haaland"));

        assertThatThrownBy(() -> playerService.create(
                new CreatePlayerCommand("Other", "Player", " @UNIQUE_HAALAND ")))
                .isInstanceOf(DuplicateTelegramUsernameException.class);

        assertThat(playerRepository.count()).isEqualTo(countBefore + 1);
    }
}
