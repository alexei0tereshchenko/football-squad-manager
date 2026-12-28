package com.footballsquad.telegram;

import com.footballsquad.telegram.internal.TelegramDraftCleanupScheduler;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import com.footballsquad.telegram.internal.TelegramWizard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TelegramDraftCleanupSchedulerTest {

    @Mock
    TelegramWizard wizard;

    @Mock
    ObjectProvider<TelegramMessageSender> senderProvider;

    @Mock
    TelegramMessageSender sender;

    private final ApplicationContextRunner schedulerRunner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulerConfiguration.class)
            .withBean(TelegramWizard.class, () -> mock(TelegramWizard.class));

    @Test
    void shouldExpireDraftsWithAvailableSender() {
        when(senderProvider.getIfAvailable()).thenReturn(sender);
        var scheduler = new TelegramDraftCleanupScheduler(wizard, senderProvider, "PT5M");

        scheduler.cleanupExpired();

        verify(wizard).expireDrafts(sender);
    }

    @Test
    void shouldExpireDraftsWithNullWhenSenderIsUnavailable() {
        when(senderProvider.getIfAvailable()).thenReturn(null);
        var scheduler = new TelegramDraftCleanupScheduler(wizard, senderProvider, "PT5M");

        scheduler.cleanupExpired();

        verify(wizard).expireDrafts(null);
    }

    @Test
    void shouldSwallowCleanupFailures() {
        when(senderProvider.getIfAvailable()).thenReturn(sender);
        doThrow(new RuntimeException("cleanup failed")).when(wizard).expireDrafts(any());
        var scheduler = new TelegramDraftCleanupScheduler(wizard, senderProvider, "PT5M");

        assertThatCode(scheduler::cleanupExpired).doesNotThrowAnyException();
    }

    @Test
    void schedulerIsAbsentWhenTelegramBotDisabled() {
        schedulerRunner.withPropertyValues("telegram.bot.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TelegramDraftCleanupScheduler.class);
                });
    }

    @Test
    void schedulerIsAbsentWhenTelegramSchedulingDisabled() {
        schedulerRunner.withPropertyValues(
                        "telegram.bot.enabled=true",
                        "telegram.scheduling.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TelegramDraftCleanupScheduler.class);
                });
    }

    @Test
    void schedulerRunsOnDaemonThreadAndShutsDownWithContext() throws Exception {
        var cleanupThread = new AtomicReference<Thread>();

        schedulerRunner.withPropertyValues(
                        "telegram.bot.enabled=true",
                        "telegram.scheduling.enabled=true",
                        "telegram.wizard.cleanup-interval=PT1H")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(TelegramDraftCleanupScheduler.class);
                    var thread = Thread.getAllStackTraces().keySet().stream()
                            .filter(candidate -> candidate.getName().equals("telegram-wizard-cleanup"))
                            .findFirst()
                            .orElseThrow();
                    assertThat(thread.isDaemon()).isTrue();
                    cleanupThread.set(thread);
                });

        cleanupThread.get().join(5000);
        assertThat(cleanupThread.get().isAlive()).isFalse();
    }

    @Configuration(proxyBeanMethods = false)
    @Import(TelegramDraftCleanupScheduler.class)
    static class SchedulerConfiguration {
    }
}
