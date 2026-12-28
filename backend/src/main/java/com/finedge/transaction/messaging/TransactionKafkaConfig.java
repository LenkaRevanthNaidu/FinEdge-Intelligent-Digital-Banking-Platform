package com.finedge.transaction.messaging;

import com.finedge.transaction.api.TransactionEvents;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Spring creates the topic at startup if it does not exist. */
@Configuration
class TransactionKafkaConfig {

    @Bean
    NewTopic transactionTopic() {
        return TopicBuilder.name(TransactionEvents.TOPIC).partitions(3).replicas(1).build();
    }
}
