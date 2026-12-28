package com.finedge.loan.messaging;

import com.finedge.loan.api.LoanEvents;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Spring creates the topic at startup if it does not exist. */
@Configuration
class LoanKafkaConfig {

    @Bean
    NewTopic loanTopic() {
        return TopicBuilder.name(LoanEvents.TOPIC).partitions(3).replicas(1).build();
    }
}
