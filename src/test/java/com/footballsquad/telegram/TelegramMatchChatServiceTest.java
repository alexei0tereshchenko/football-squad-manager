package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.telegram.internal.TelegramMatchChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
class TelegramMatchChatServiceTest {

    @Autowired
    TelegramMatchChatService matchChatService;

    @Test
    void shouldInsertAndUpdateChatIdForMatch() {
        var matchId = UUID.randomUUID();

        matchChatService.record(matchId, 1001L);

        assertThat(matchChatService.findChatId(matchId)).contains(1001L);
        assertThat(matchChatService.findByMatchId(matchId)).isPresent();

        matchChatService.record(matchId, 2002L);

        assertThat(matchChatService.findChatId(matchId)).contains(2002L);
        assertThat(matchChatService.findByMatchId(matchId).orElseThrow().getChatId())
                .isEqualTo(2002L);
    }

    @Test
    void shouldReturnEmptyChatIdForUnknownMatch() {
        var matchId = UUID.randomUUID();

        assertThat(matchChatService.findChatId(matchId)).isEmpty();
    }

    @Test
    void shouldStorePollMessageIdAndReminderTimestamp() {
        var matchId = UUID.randomUUID();
        matchChatService.record(matchId, 1001L);

        matchChatService.updatePollMessageId(matchId, 777);
        var entity = matchChatService.findByMatchId(matchId).orElseThrow();
        assertThat(entity.getPollMessageId()).isEqualTo(777);

        matchChatService.markReminderSent(matchId);

        var updated = matchChatService.findByMatchId(matchId).orElseThrow();
        assertThat(updated.getPollMessageId()).isEqualTo(777);
        assertThat(updated.getReminderSentAt()).isNotNull();
    }
}
