package com.footballsquad.telegram.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "telegram.bot.enabled", havingValue = "true", matchIfMissing = false)
@ConditionalOnProperty(name = "telegram.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class TelegramSchedulingConfiguration {
}
