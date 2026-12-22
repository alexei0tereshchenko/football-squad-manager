package com.footballsquad.player;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class PlayerTest {

    @Test
    void shouldCreatePlayerWithNormalizedTelegram() {
        var id = UUID.randomUUID();

        var player = new Player(id, "Erling", "Haaland", "@Haaland9");

        assertThat(player.id()).isEqualTo(id);
        assertThat(player.firstName()).isEqualTo("Erling");
        assertThat(player.lastName()).isEqualTo("Haaland");
        assertThat(player.telegramUsername()).isEqualTo("haaland9");
    }

    @Test
    void shouldAllowPlayerWithoutTelegram() {
        var player = new Player(UUID.randomUUID(), "Erling", "Haaland", null);

        assertThat(player.telegramUsername()).isNull();
    }

    @Test
    void shouldRejectBlankFirstName() {
        assertThatThrownBy(() -> new Player(UUID.randomUUID(), " ", "Haaland", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectBlankLastName() {
        assertThatThrownBy(() -> new Player(UUID.randomUUID(), "Erling", "", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectInvalidTelegramUsername() {
        assertThatThrownBy(() -> new Player(UUID.randomUUID(), "Erling", "Haaland", "@bad name!"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}