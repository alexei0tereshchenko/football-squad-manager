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

    @Test
    void shouldAcceptTelegramUsernameAtLengthBoundaries() {
        assertThat(new Player(UUID.randomUUID(), "Erling", "Haaland", "abcde").telegramUsername())
                .isEqualTo("abcde");
        assertThat(new Player(UUID.randomUUID(), "Erling", "Haaland", "a" + "b".repeat(31)).telegramUsername())
                .isEqualTo("a" + "b".repeat(31));
    }

    @Test
    void shouldRejectTelegramUsernameOfFourAndThirtyThreeCharacters() {
        assertThatThrownBy(() -> new Player(UUID.randomUUID(), "Erling", "Haaland", "abcd"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Player(UUID.randomUUID(), "Erling", "Haaland", "a" + "b".repeat(32)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldAcceptNamesOfLength255() {
        var name = "a".repeat(255);
        var player = new Player(UUID.randomUUID(), name, name, null);

        assertThat(player.firstName()).isEqualTo(name);
        assertThat(player.lastName()).isEqualTo(name);
    }

    @Test
    void shouldRejectNamesLongerThan255() {
        var tooLong = "a".repeat(256);
        assertThatThrownBy(() -> new Player(UUID.randomUUID(), tooLong, "Haaland", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Player(UUID.randomUUID(), "Erling", tooLong, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}