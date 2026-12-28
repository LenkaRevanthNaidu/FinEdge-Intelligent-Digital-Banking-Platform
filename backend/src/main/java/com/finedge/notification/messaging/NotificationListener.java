package com.finedge.notification.messaging;

import com.finedge.common.messaging.EventReader;
import com.finedge.common.messaging.UnreadableEventException;
import com.finedge.fraud.api.FraudEvents;
import com.finedge.loan.api.LoanEvents;
import com.finedge.notification.service.NotificationWriter;
import com.finedge.transaction.api.TransactionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.SameIntervalTopicReuseStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/** Its own consumer group and its own retry topics, so a problem here never repeats a fraud check. */
@Component
class NotificationListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);

    private final EventReader reader;
    private final NotificationWriter writer;

    NotificationListener(EventReader reader, NotificationWriter writer) {
        this.reader = reader;
        this.writer = writer;
    }

    @RetryableTopic(attempts = "${finedge.messaging.consumer-attempts}",
            backoff = @Backoff(delayExpression = "${finedge.messaging.consumer-retry-delay-ms}"),
            sameIntervalTopicReuseStrategy = SameIntervalTopicReuseStrategy.SINGLE_TOPIC,
            retryTopicSuffix = ".notification-retry", dltTopicSuffix = ".notification-dlt",
            exclude = UnreadableEventException.class, traversingCauses = "true")
    @KafkaListener(topics = {TransactionEvents.TOPIC, LoanEvents.TOPIC, FraudEvents.TOPIC},
            groupId = NotificationWriter.CONSUMER)
    void onEvent(String message) {
        writer.handle(reader.read(message));
    }

    @DltHandler
    void onDeadLetter(String message, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
                      @Header(KafkaHeaders.OFFSET) long offset) {
        log.error("A notification could not be created. See topic {} at offset {}", topic, offset);
    }
}
