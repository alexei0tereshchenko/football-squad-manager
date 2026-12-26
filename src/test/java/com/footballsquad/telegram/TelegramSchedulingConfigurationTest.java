package com.footballsquad.telegram;

import com.footballsquad.telegram.internal.TelegramDraftCleanupScheduler;
import com.footballsquad.telegram.internal.TelegramSchedulingConfiguration;
import com.footballsquad.telegram.internal.TelegramWizard;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class TelegramSchedulingConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class)
            .withBean(TelegramWizard.class, () -> mock(TelegramWizard.class));

    @Test
    void schedulingIsDisabledWhenTelegramBotDisabled() {
        runner.withPropertyValues(
                        "telegram.bot.enabled=false",
                        "telegram.bot.token=test-token",
                        "telegram.bot.username=test_bot")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TelegramSchedulingConfiguration.class);
                    assertThat(context).doesNotHaveBean(TelegramDraftCleanupScheduler.class);
                });
    }

    @Test
    void schedulingIsEnabledWhenTelegramBotEnabled() {
        runner.withPropertyValues(
                        "telegram.bot.enabled=true",
                        "telegram.bot.token=test-token",
                        "telegram.bot.username=test_bot")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(TelegramSchedulingConfiguration.class);
                    assertThat(context).hasSingleBean(TelegramDraftCleanupScheduler.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @Import({TelegramSchedulingConfiguration.class, TelegramDraftCleanupScheduler.class})
    static class TestConfiguration {
    }
}
