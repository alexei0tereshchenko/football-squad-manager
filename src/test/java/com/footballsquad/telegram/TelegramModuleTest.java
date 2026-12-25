package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.telegram.internal.TelegramCommandHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = {
        "telegram.bot.enabled=false",
        "telegram.bot.token=test-token",
        "telegram.bot.username=test_bot"
})
class TelegramModuleTest {

    @Autowired
    TelegramCommandHandler handler;

    @Test
    void shouldReplyToStartCommand() {
        var reply = handler.handle("/start", 1L);

        assertThat(reply).isPresent();
        assertThat(reply.get()).isNotBlank();
    }

    @Test
    void shouldIgnoreUnknownCommand() {
        assertThat(handler.handle("/unknown", 1L)).isEmpty();
    }
}
