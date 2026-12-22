package com.footballsquad.player;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@ApplicationModuleTest
@Testcontainers
class PlayerServiceTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");
    @Autowired
    PlayerService playerService;

    @Test
    void shouldCreatePlayerAndPublishEvent(Scenario scenario) {
        var command = new CreatePlayerCommand("Erling", "Haaland", "@Haaland9");

        scenario.stimulate(() -> playerService.create(command))
                .andWaitForEventOfType(PlayerCreatedEvent.class)
                .matching(event -> event.firstName().equals("Erling")
                        && event.telegramUsername().equals("haaland9"))
                .toArrive();
    }
}