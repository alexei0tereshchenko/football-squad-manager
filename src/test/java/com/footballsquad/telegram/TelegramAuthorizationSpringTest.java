package com.footballsquad.telegram;

import com.footballsquad.telegram.internal.TelegramAuthorization;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramAuthorizationSpringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(TelegramAuthorizationConfiguration.class);

    @Test
    void authorizationBeanIsAbsentWhenBotDisabledEvenWithMalformedWhitelist() {
        runner.withPropertyValues(
                        "telegram.bot.enabled=false",
                        "telegram.bot.allowed-chat-ids=abc")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TelegramAuthorization.class);
                });
    }

    @Test
    void contextFailsWhenBotEnabledWithMalformedWhitelist() {
        runner.withPropertyValues(
                        "telegram.bot.enabled=true",
                        "telegram.bot.allowed-chat-ids=abc")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalArgumentException.class);
                });
    }

    @Test
    void contextFailsWhenBotEnabledWithoutWhitelistOrAllowAll() {
        runner.withPropertyValues("telegram.bot.enabled=true")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalStateException.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @Import(TelegramAuthorization.class)
    static class TelegramAuthorizationConfiguration {
    }
}
