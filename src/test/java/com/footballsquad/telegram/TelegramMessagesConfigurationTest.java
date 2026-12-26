package com.footballsquad.telegram;

import com.footballsquad.telegram.internal.TelegramMessagesConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramMessagesConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TelegramMessagesConfiguration.class);

    @Test
    void clockBeanIsAbsentWhenTelegramBotDisabled() {
        contextRunner.withPropertyValues("telegram.bot.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(Clock.class);
                });
    }

    @Test
    void clockBeanIsPresentWhenTelegramBotEnabled() {
        contextRunner.withPropertyValues("telegram.bot.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(Clock.class);
                });
    }

    @Test
    void clockBeanCanBeOverridden() {
        var customClock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);

        contextRunner.withPropertyValues("telegram.bot.enabled=true")
                .withBean(Clock.class, () -> customClock)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(Clock.class);
                    assertThat(context.getBean(Clock.class)).isSameAs(customClock);
                });
    }
}
