package com.finedge.customer.messaging;

import com.finedge.customer.api.CustomerEvents;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Spring creates the topic at startup if it does not exist. */
@Configuration
class CustomerKafkaConfig {

    @Bean
    NewTopic customerTopic() {
        return TopicBuilder.name(CustomerEvents.TOPIC).partitions(3).replicas(1).build();
    }
}
