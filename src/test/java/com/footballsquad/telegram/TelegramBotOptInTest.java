package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.MatchService;
import com.footballsquad.telegram.internal.TelegramAuthorization;
import com.footballsquad.telegram.internal.TelegramBot;
import com.footballsquad.telegram.internal.TelegramDraftCleanupScheduler;
import com.footballsquad.telegram.internal.TelegramMatchChatService;
import com.footballsquad.telegram.internal.TelegramMatchNotificationService;
import com.footballsquad.telegram.internal.TelegramWizard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.TestPropertySource;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "telegram.bot.enabled=false")
class TelegramBotOptInTest {

    @Autowired
    ApplicationContext context;

    private final ApplicationContextRunner wizardRunner = new ApplicationContextRunner()
            .withUserConfiguration(WizardConfiguration.class)
            .withInitializer(context -> context.getBeanFactory().registerSingleton(
                    "matchService", mock(MatchService.class)))
            .withBean(TelegramMatchChatService.class, () -> mock(TelegramMatchChatService.class))
            .withBean(TelegramMatchNotificationService.class,
                    () -> mock(TelegramMatchNotificationService.class))
            .withBean("telegramMessageSource", MessageSource.class, () -> mock(MessageSource.class))
            .withBean(Clock.class, Clock::systemUTC);

    @Test
    void telegramBotAndAuthorizationBeansAreAbsentWhenDisabled() {
        assertThat(context.getBeansOfType(TelegramBot.class)).isEmpty();
        assertThat(context.getBeansOfType(TelegramAuthorization.class)).isEmpty();
        assertThat(context.getBeansOfType(TelegramDraftCleanupScheduler.class)).isEmpty();
        assertThat(context.getBeansOfType(TelegramWizard.class)).isEmpty();
    }

    @Test
    void telegramWizardIsAbsentWhenDisabled() {
        wizardRunner.withPropertyValues("telegram.bot.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TelegramWizard.class);
                });
    }

    @Test
    void telegramWizardIsPresentWhenEnabled() {
        wizardRunner.withPropertyValues("telegram.bot.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(TelegramWizard.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @Import(TelegramWizard.class)
    static class WizardConfiguration {
    }
}
