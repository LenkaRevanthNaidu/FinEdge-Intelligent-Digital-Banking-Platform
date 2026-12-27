package com.finedge.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class TimeConfig {

    /** Injecting a Clock, instead of calling Instant.now(), lets tests control time. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
