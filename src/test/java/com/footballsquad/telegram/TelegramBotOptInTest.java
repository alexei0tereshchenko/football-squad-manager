package com.footballsquad.telegram;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.telegram.internal.TelegramAuthorization;
import com.footballsquad.telegram.internal.TelegramBot;
import com.footballsquad.telegram.internal.TelegramDraftCleanupScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "telegram.bot.enabled=false")
class TelegramBotOptInTest {

    @Autowired
    ApplicationContext context;

    @Test
    void telegramBotAndAuthorizationBeansAreAbsentWhenDisabled() {
        assertThat(context.getBeansOfType(TelegramBot.class)).isEmpty();
        assertThat(context.getBeansOfType(TelegramAuthorization.class)).isEmpty();
        assertThat(context.getBeansOfType(TelegramDraftCleanupScheduler.class)).isEmpty();
    }
}
