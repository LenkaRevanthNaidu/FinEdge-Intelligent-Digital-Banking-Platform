package com.finedge.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Switches on @Scheduled, which the outbox relay uses. Spring Boot switches on Kafka by itself. */
@Configuration
@EnableScheduling
class MessagingConfig {
}
