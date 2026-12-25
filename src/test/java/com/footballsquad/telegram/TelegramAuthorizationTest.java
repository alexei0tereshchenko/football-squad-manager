package com.footballsquad.telegram;

import com.footballsquad.telegram.internal.TelegramAuthorization;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TelegramAuthorizationTest {

    @Test
    void failsStartupWhenBothWhitelistsAreEmptyAndAllowAllIsFalse() {
        assertThatThrownBy(() -> new TelegramAuthorization("", "", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TELEGRAM_BOT_ALLOW_ALL=true");
    }

    @Test
    void treatsWhitespaceOnlyWhitelistAsEmptyAndFailsClosed() {
        assertThatThrownBy(() -> new TelegramAuthorization("   ", "  \t ", false))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void treatsCommaOnlyWhitelistAsEmptyAndFailsClosed() {
        assertThatThrownBy(() -> new TelegramAuthorization(",", "", false))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void allowsAnyChatAndUserWhenBothWhitelistsAreEmptyAndAllowAllIsTrue() {
        var authorization = new TelegramAuthorization("", "", true);

        assertThat(authorization.isAllowed(1L, 2L)).isTrue();
        assertThat(authorization.isAllowed(-100123L, null)).isTrue();
    }

    @Test
    void parsesWhitelistLenientlyAroundEmptyEntries() {
        var authorization = new TelegramAuthorization("1,,2", "", false);

        assertThat(authorization.isAllowed(1L, null)).isTrue();
        assertThat(authorization.isAllowed(2L, null)).isTrue();
        assertThat(authorization.isAllowed(3L, null)).isFalse();
    }

    @Test
    void rejectsNonNumericWhitelistEntry() {
        assertThatThrownBy(() -> new TelegramAuthorization("abc", "", false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("abc");
    }

    @Test
    void collapsesDuplicateWhitelistEntries() {
        var authorization = new TelegramAuthorization("1,1", "", false);

        assertThat(authorization.isAllowed(1L, null)).isTrue();
        assertThat(authorization.isAllowed(2L, null)).isFalse();
    }

    @Test
    void allowAllDoesNotBypassConfiguredWhitelist() {
        var authorization = new TelegramAuthorization("100", "", true);

        assertThat(authorization.isAllowed(100L, null)).isTrue();
        assertThat(authorization.isAllowed(200L, null)).isFalse();
        assertThat(authorization.isAllowed(200L, 42L)).isFalse();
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
