package com.finedge.fraud.messaging;

import com.finedge.fraud.api.FraudEvents;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Spring creates the topic at startup if it does not exist. */
@Configuration
class FraudKafkaConfig {

    @Bean
    NewTopic fraudTopic() {
        return TopicBuilder.name(FraudEvents.TOPIC).partitions(3).replicas(1).build();
    }
}
