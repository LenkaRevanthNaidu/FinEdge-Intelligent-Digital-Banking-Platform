package com.finedge.fraud.messaging;

import com.finedge.common.messaging.EventEnvelope;
import com.finedge.common.messaging.EventReader;
import com.finedge.common.messaging.UnreadableEventException;
import com.finedge.fraud.service.FraudDetectionService;
import com.finedge.transaction.api.TransactionEvents;
import com.finedge.transaction.api.TransactionEvents.TransferCompleted;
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

/**
 * Reads transfers in its own consumer group, so the notification module gets every event as well. A
 * failed message moves to a retry topic and lets the others pass. After the last try it goes to the
 * dead-letter topic.
 */
@Component
class FraudListener {

    private static final Logger log = LoggerFactory.getLogger(FraudListener.class);

    private final EventReader reader;
    private final FraudDetectionService detection;

    FraudListener(EventReader reader, FraudDetectionService detection) {
        this.reader = reader;
        this.detection = detection;
    }

    @RetryableTopic(attempts = "${finedge.messaging.consumer-attempts}",
            backoff = @Backoff(delayExpression = "${finedge.messaging.consumer-retry-delay-ms}"),
            sameIntervalTopicReuseStrategy = SameIntervalTopicReuseStrategy.SINGLE_TOPIC,
            retryTopicSuffix = ".fraud-retry", dltTopicSuffix = ".fraud-dlt",
            exclude = UnreadableEventException.class, traversingCauses = "true")
    @KafkaListener(topics = TransactionEvents.TOPIC, groupId = FraudDetectionService.CONSUMER)
    void onTransaction(String message) {
        EventEnvelope event = reader.read(message);
        if (event.type().equals(TransferCompleted.class.getSimpleName())) {
            detection.check(event.id(), reader.data(event, TransferCompleted.class));
        }
    }

    /** The message stays in the dead-letter topic for a person to look at. Its content is not logged. */
    @DltHandler
    void onDeadLetter(String message, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
                      @Header(KafkaHeaders.OFFSET) long offset) {
        log.error("A transfer could not be checked for fraud. See topic {} at offset {}", topic, offset);
    }
}
