package com.footballsquad.telegram;

import com.footballsquad.telegram.internal.TelegramAuthorization;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramAuthorizationTest {

    @Test
    void allowsAnyChatAndUserWhenBothWhitelistsAreEmpty() {
        var authorization = new TelegramAuthorization("", "");

        assertThat(authorization.isAllowed(1L, 2L)).isTrue();
        assertThat(authorization.isAllowed(-100123L, null)).isTrue();
    }

    @Test
    void allowsOnlyMatchingChatWhenChatWhitelistIsConfigured() {
        var authorization = new TelegramAuthorization("123, -100456", "");

        assertThat(authorization.isAllowed(123L, null)).isTrue();
        assertThat(authorization.isAllowed(-100456L, 999L)).isTrue();
        assertThat(authorization.isAllowed(999L, 999L)).isFalse();
    }

    @Test
    void allowsOnlyMatchingUserWhenUserWhitelistIsConfigured() {
        var authorization = new TelegramAuthorization("", "42, 77");

        assertThat(authorization.isAllowed(1L, 42L)).isTrue();
        assertThat(authorization.isAllowed(1L, 77L)).isTrue();
        assertThat(authorization.isAllowed(42L, 43L)).isFalse();
    }

    @Test
    void allowsMatchingChatOrMatchingUserWhenBothWhitelistsAreConfigured() {
        var authorization = new TelegramAuthorization("100", "42");

        assertThat(authorization.isAllowed(100L, 1L)).isTrue();
        assertThat(authorization.isAllowed(200L, 42L)).isTrue();
        assertThat(authorization.isAllowed(200L, 1L)).isFalse();
    }

    @Test
    void handlesNullUserIdWithChatWhitelist() {
        var authorization = new TelegramAuthorization("100", "");

        assertThat(authorization.isAllowed(100L, null)).isTrue();
        assertThat(authorization.isAllowed(200L, null)).isFalse();
    }

    @Test
    void rejectsNullUserIdWhenOnlyUserWhitelistIsConfigured() {
        var authorization = new TelegramAuthorization("", "42");

        assertThat(authorization.isAllowed(100L, null)).isFalse();
    }

    @Test
    void rejectsNullUserIdWhenChatDoesNotMatch() {
        var authorization = new TelegramAuthorization("100", "42");

        assertThat(authorization.isAllowed(200L, null)).isFalse();
    }
}
