package com.footballsquad.player;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    @Test
    void shouldTrimNames() {
        var player = new Player(UUID.randomUUID(), "  Erling ", " Haaland  ", null);
        assertThat(player.firstName()).isEqualTo("Erling");
        assertThat(player.lastName()).isEqualTo("Haaland");
    }

    @Test
    void shouldRejectNullId() {
        assertThatThrownBy(() -> new Player(null, "Erling", "Haaland", null))
                .isInstanceOf(NullPointerException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1haaland", "_haaland", "abcd", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "haaland!"})
    void shouldRejectInvalidTelegram(String username) {
        assertThatThrownBy(() -> new Player(UUID.randomUUID(), "Erling", "Haaland", username))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldNormalizeBlankTelegramToNull() {
        var player = new Player(UUID.randomUUID(), "Erling", "Haaland", "   ");
        assertThat(player.telegramUsername()).isNull();
    }
}