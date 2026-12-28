package com.finedge.account.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finedge.account.service.AccountSummary;
import com.finedge.account.service.AccountSummaryService;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

@Configuration
class AccountCacheConfig {

    /** Plain JSON of one known class. Java serialization, the default, is unreadable and less safe. */
    @Bean
    RedisCacheManagerBuilderCustomizer accountSummaryCache(
            ObjectMapper json, @Value("${finedge.cache.account-summary-ttl}") Duration timeToLive) {
        return builder -> builder.withCacheConfiguration(AccountSummaryService.CACHE,
                RedisCacheConfiguration.defaultCacheConfig()
                        .entryTtl(timeToLive)
                        .prefixCacheNameWith("finedge:")
                        .disableCachingNullValues()
                        .serializeValuesWith(SerializationPair.fromSerializer(
                                new Jackson2JsonRedisSerializer<>(json, AccountSummary.class))));
    }
}
