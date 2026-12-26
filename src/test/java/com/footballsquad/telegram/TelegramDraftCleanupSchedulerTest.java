package com.footballsquad.telegram;

import com.footballsquad.telegram.internal.TelegramDraftCleanupScheduler;
import com.footballsquad.telegram.internal.TelegramMessageSender;
import com.footballsquad.telegram.internal.TelegramWizard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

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

    @Test
    void shouldExpireDraftsWithAvailableSender() {
        when(senderProvider.getIfAvailable()).thenReturn(sender);
        var scheduler = new TelegramDraftCleanupScheduler(wizard, senderProvider);

        scheduler.cleanupExpired();

        verify(wizard).expireDrafts(sender);
    }

    @Test
    void shouldExpireDraftsWithNullWhenSenderIsUnavailable() {
        when(senderProvider.getIfAvailable()).thenReturn(null);
        var scheduler = new TelegramDraftCleanupScheduler(wizard, senderProvider);

        scheduler.cleanupExpired();

        verify(wizard).expireDrafts(null);
    }
}
