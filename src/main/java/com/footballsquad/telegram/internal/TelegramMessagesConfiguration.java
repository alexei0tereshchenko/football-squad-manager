package com.footballsquad.telegram.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import java.time.Clock;

@Configuration
public class TelegramMessagesConfiguration {

    @Bean("telegramMessageSource")
    public MessageSource telegramMessageSource() {
        var ms = new ReloadableResourceBundleMessageSource();
        ms.setBasename("classpath:telegram/messages");
        ms.setDefaultEncoding("UTF-8");
        ms.setFallbackToSystemLocale(false);
        return ms;
    }

    @Bean
    @ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = false)
    @ConditionalOnMissingBean(Clock.class)
    public Clock telegramClock() {
        return Clock.systemDefaultZone();
    }
}
