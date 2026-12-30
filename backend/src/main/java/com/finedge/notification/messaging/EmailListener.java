package com.finedge.notification.messaging;

import com.finedge.auth.api.AuthEvents;
import com.finedge.common.messaging.EventReader;
import com.finedge.common.messaging.UnreadableEventException;
import com.finedge.customer.api.CustomerEvents;
import com.finedge.fraud.api.FraudEvents;
import com.finedge.notification.service.EmailNotifier;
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

/**
 * Sends mails in its own consumer group. A slow or stopped mail server delays only mails: transfers,
 * fraud checks and the messages inside the app do not wait for it.
 */
@Component
class EmailListener {

    private static final Logger log = LoggerFactory.getLogger(EmailListener.class);

    private final EventReader reader;
    private final EmailNotifier notifier;

    EmailListener(EventReader reader, EmailNotifier notifier) {
        this.reader = reader;
        this.notifier = notifier;
    }

    /** Few messages at a time, because Kafka expects a sign of life every 5 minutes and mail servers can be slow. */
    @RetryableTopic(attempts = "${finedge.mail.attempts}",
            backoff = @Backoff(delayExpression = "${finedge.mail.retry-delay-ms}"),
            sameIntervalTopicReuseStrategy = SameIntervalTopicReuseStrategy.SINGLE_TOPIC,
            retryTopicSuffix = ".email-retry", dltTopicSuffix = ".email-dlt",
            exclude = UnreadableEventException.class, traversingCauses = "true")
    @KafkaListener(topics = {AuthEvents.TOPIC, CustomerEvents.TOPIC, TransactionEvents.TOPIC, FraudEvents.TOPIC},
            groupId = EmailNotifier.CONSUMER, properties = "max.poll.records=10")
    void onEvent(String message) {
        notifier.handle(reader.read(message));
    }

    @DltHandler
    void onDeadLetter(String message, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
                      @Header(KafkaHeaders.OFFSET) long offset) {
        log.error("A mail could not be sent. Is the mail server running? See topic {} at offset {}", topic, offset);
    }
}
