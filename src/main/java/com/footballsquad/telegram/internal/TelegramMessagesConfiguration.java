package com.footballsquad.telegram.internal;

import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class TelegramMessagesConfiguration {

    @Bean("telegramMessageSource")
    public MessageSource telegramMessageSource() {
        var ms = new ReloadableResourceBundleMessageSource();
        ms.setBasename("classpath:telegram/messages");
        ms.setDefaultEncoding("UTF-8");
        ms.setFallbackToSystemLocale(false);
        return ms;
    }
}
