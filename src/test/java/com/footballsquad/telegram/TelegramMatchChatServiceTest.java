package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.telegram.internal.TelegramMatchChatRepository;
import com.footballsquad.telegram.internal.TelegramMatchChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
class TelegramMatchChatServiceTest {

    @Autowired
    TelegramMatchChatService matchChatService;

    @Autowired
    TelegramMatchChatRepository matchChatRepository;

    @Test
    void shouldInsertAndUpdateChatIdForMatch() {
        var matchId = UUID.randomUUID();

        matchChatService.record(matchId, 1001L);
        var inserted = matchChatService.findByMatchId(matchId).orElseThrow();

        assertThat(matchChatService.findChatId(matchId)).contains(1001L);
        assertThat(inserted.getChatId()).isEqualTo(1001L);

        matchChatService.record(matchId, 2002L);

        assertThat(matchChatService.findChatId(matchId)).contains(2002L);
        var updated = matchChatService.findByMatchId(matchId).orElseThrow();
        assertThat(updated.getChatId()).isEqualTo(2002L);
        assertThat(updated.getCreatedAt()).isEqualTo(inserted.getCreatedAt());
    }

    @Test
    void shouldReturnEmptyChatIdForUnknownMatch() {
        var matchId = UUID.randomUUID();

        assertThat(matchChatService.findChatId(matchId)).isEmpty();
    }

    @Test
    void shouldConvergeConcurrentRecordCallsForNewMatch() throws Exception {
        var matchId = UUID.randomUUID();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                matchChatService.record(matchId, 1001L);
                return null;
            });
            var second = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                matchChatService.record(matchId, 2002L);
                return null;
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(matchChatRepository.count()).isEqualTo(1);
        var row = matchChatService.findByMatchId(matchId).orElseThrow();
        assertThat(row.getChatId()).isIn(1001L, 2002L);
    }

    @Test
    void shouldUpsertWithPollMessageAndUpdateBothFields() {
        var matchId = UUID.randomUUID();

        matchChatService.upsertWithPollMessage(matchId, 1001L, 777);

        var inserted = matchChatService.findByMatchId(matchId).orElseThrow();
        assertThat(inserted.getChatId()).isEqualTo(1001L);
        assertThat(inserted.getPollMessageId()).isEqualTo(777);

        matchChatService.upsertWithPollMessage(matchId, 2002L, 888);

        var updated = matchChatService.findByMatchId(matchId).orElseThrow();
        assertThat(updated.getChatId()).isEqualTo(2002L);
        assertThat(updated.getPollMessageId()).isEqualTo(888);
        assertThat(updated.getCreatedAt()).isEqualTo(inserted.getCreatedAt());
    }

    @Test
    void shouldClaimReminderOnceAndAllowReclaimAfterRelease() {
        var matchId = UUID.randomUUID();
        matchChatService.record(matchId, 1001L);

        assertThat(matchChatService.tryClaimReminder(matchId)).isTrue();
        assertThat(matchChatService.tryClaimReminder(matchId)).isFalse();
        assertThat(matchChatService.findByMatchId(matchId).orElseThrow().getReminderSentAt())
                .isNotNull();

        matchChatService.releaseReminderClaim(matchId);

        assertThat(matchChatService.findByMatchId(matchId).orElseThrow().getReminderSentAt())
                .isNull();
        assertThat(matchChatService.tryClaimReminder(matchId)).isTrue();
    }

    @Test
    void shouldStorePollMessageIdAndReminderTimestamp() {
        var matchId = UUID.randomUUID();
        matchChatService.record(matchId, 1001L);

        matchChatService.upsertWithPollMessage(matchId, 1001L, 777);
        var entity = matchChatService.findByMatchId(matchId).orElseThrow();
        assertThat(entity.getPollMessageId()).isEqualTo(777);

        matchChatService.markReminderSent(matchId);

        var updated = matchChatService.findByMatchId(matchId).orElseThrow();
        assertThat(updated.getPollMessageId()).isEqualTo(777);
        assertThat(updated.getReminderSentAt()).isNotNull();
    }
}
