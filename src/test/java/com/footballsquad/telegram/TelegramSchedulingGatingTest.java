package com.footballsquad.telegram;

import com.footballsquad.match.MatchService;
import com.footballsquad.telegram.internal.TelegramDraftCleanupScheduler;
import com.footballsquad.telegram.internal.TelegramMatchChatService;
import com.footballsquad.telegram.internal.TelegramMatchNotificationService;
import com.footballsquad.telegram.internal.TelegramMatchReminderScheduler;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import com.footballsquad.telegram.internal.TelegramSchedulingConfiguration;
import com.footballsquad.telegram.internal.TelegramWizard;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TelegramSchedulingGatingTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingConfiguration.class);

    @Test
    void schedulersAndSchedulingConfigurationAreAbsentByDefault() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(TelegramSchedulingConfiguration.class);
            assertThat(context).doesNotHaveBean(TelegramMatchReminderScheduler.class);
            assertThat(context).doesNotHaveBean(TelegramDraftCleanupScheduler.class);
        });
    }

    @Test
    void schedulersAndSchedulingConfigurationAreAbsentWhenBotDisabled() {
        runner.withPropertyValues(
                        "telegram.bot.enabled=false",
                        "telegram.scheduling.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TelegramSchedulingConfiguration.class);
                    assertThat(context).doesNotHaveBean(TelegramMatchReminderScheduler.class);
                    assertThat(context).doesNotHaveBean(TelegramDraftCleanupScheduler.class);
                });
    }

    @Test
    void schedulersAndSchedulingConfigurationAreAbsentWhenSchedulingDisabled() {
        runner.withPropertyValues(
                        "telegram.bot.enabled=true",
                        "telegram.scheduling.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TelegramSchedulingConfiguration.class);
                    assertThat(context).doesNotHaveBean(TelegramMatchReminderScheduler.class);
                    assertThat(context).doesNotHaveBean(TelegramDraftCleanupScheduler.class);
                });
    }

    @Test
    void schedulersAndSchedulingConfigurationArePresentWhenBotAndSchedulingEnabled() {
        runner.withPropertyValues(
                        "telegram.bot.enabled=true",
                        "telegram.scheduling.enabled=true",
                        "telegram.bot.token=test",
                        "telegram.bot.username=test_bot",
                        "telegram.wizard.cleanup-interval=PT1H",
                        "telegram.reminder.check-interval=PT1H")
                .withBean(TelegramMatchChatService.class, () -> {
                    var chatService = mock(TelegramMatchChatService.class);
                    when(chatService.findPendingReminders()).thenReturn(List.of());
                    return chatService;
                })
                .withInitializer(context -> context.getBeanFactory().registerSingleton(
                        "matchService", mock(MatchService.class)))
                .withBean(TelegramMatchNotificationService.class,
                        () -> mock(TelegramMatchNotificationService.class))
                .withBean(TelegramMessageSender.class, () -> mock(TelegramMessageSender.class))
                .withBean(TelegramWizard.class, () -> mock(TelegramWizard.class))
                .withBean(Clock.class, () -> Clock.fixed(
                        Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(TelegramSchedulingConfiguration.class);
                    assertThat(context).hasSingleBean(TelegramMatchReminderScheduler.class);
                    assertThat(context).hasSingleBean(TelegramDraftCleanupScheduler.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @Import({
            TelegramSchedulingConfiguration.class,
            TelegramMatchReminderScheduler.class,
            TelegramDraftCleanupScheduler.class
    })
    static class SchedulingConfiguration {
    }
}
