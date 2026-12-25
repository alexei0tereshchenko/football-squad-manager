package com.footballsquad.telegram;

import org.springframework.context.support.ResourceBundleMessageSource;

final class TestTelegramMessages {

    private TestTelegramMessages() {
    }

    static ResourceBundleMessageSource newMessageSource() {
        var messages = new ResourceBundleMessageSource();
        messages.setBasename("telegram/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }
}
