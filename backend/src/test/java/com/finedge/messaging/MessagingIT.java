package com.finedge.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import com.finedge.common.messaging.EventOutbox;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The outbox, repeated deliveries, retries and dead-letter topics, against a real Kafka. */
class MessagingIT extends BankingIT {

    private static final String TOPIC = "finedge.transactions";

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private ConsumerFactory<String, String> consumers;

    @Autowired
    private EventOutbox outbox;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void eventIsSavedOnlyTogetherWithItsBusinessChange() {
        UUID key = UUID.randomUUID();
        assertThatThrownBy(() -> outbox.add(TOPIC, key, Map.of())).isInstanceOf(IllegalTransactionStateException.class);
        new TransactionTemplate(transactionManager).executeWithoutResult(transaction -> {
            outbox.add(TOPIC, key, Map.of());
            transaction.setRollbackOnly();
        });
        assertThat(jdbc.sql("select count(*) from outbox_events where message_key = ?").param(key.toString())
                .query(Long.class).single()).isZero();
    }

    @Test
    void repeatedDeliveryNotifiesOnce() throws Exception {
        Holder asha = holder("100.00");
        eventually(() -> assertThat(unread(asha)).isEqualTo(1));
        String payload = jdbc.sql("select payload from outbox_events where message_key = ?").param(asha.accountId())
                .query(String.class).single();
        kafka.send(TOPIC, asha.accountId(), payload).get();
        // Same key, so same partition: when the second message has arrived, the repeat is done as well.
        deposit(asha, newKey(), "5.00").andExpect(status().isCreated());
        eventually(() -> assertThat(unread(asha)).isGreaterThanOrEqualTo(2));
        assertThat(unread(asha)).isEqualTo(2);
    }

    @Test
    void notificationsBelongToOneUser() throws Exception {
        Holder asha = holder("100.00");
        eventually(() -> assertThat(unread(asha)).isEqualTo(1));
        String id = read(getJson("/api/v1/notifications", asha.authorization()).andReturn(), "$.items[0].id");
        String path = "/api/v1/notifications/" + id + "/read";
        mvc.perform(post(path).header("Authorization", newCustomer())).andExpect(status().isNotFound());
        mvc.perform(post(path).header("Authorization", asha.authorization())).andExpect(status().isOk());
        getJson("/api/v1/notifications/unread-count", asha.authorization()).andExpect(jsonPath("$.unread").value(0));
    }

    @Test
    void brokenMessageGoesStraightToTheDeadLetterTopics() throws Exception {
        String key = UUID.randomUUID().toString();
        try (Consumer<String, String> reader = readerOf(TOPIC + ".fraud-retry", TOPIC + ".fraud-dlt",
                TOPIC + ".notification-dlt")) {
            kafka.send(TOPIC, key, "this is not JSON").get();
            assertThat(topicsReached(reader, key, 2))
                    .containsExactlyInAnyOrder(TOPIC + ".fraud-dlt", TOPIC + ".notification-dlt");
        }
    }

    /** The transfer does not exist, so the alert breaks a foreign key each time. */
    @Test
    void failingMessageIsRetriedThreeTimesAndThenSetAside() throws Exception {
        String key = UUID.randomUUID().toString();
        String event = """
                {"id":"%1$s","type":"TransferCompleted","occurredAt":"2026-12-28T10:00:00Z","data":{
                 "transactionId":"%1$s","senderUserId":"%1$s","senderCustomerId":"%1$s","fromAccountId":"%1$s",
                 "fromAccountNumber":"100000000017","receiverUserId":"%1$s","toAccountNumber":"100000000025",
                 "amount":"90000.00","balanceAfter":"0.00","betweenOwnAccounts":false,"beneficiaryAddedAt":null,
                 "completedAt":"2026-12-28T10:00:00Z"}}""".formatted(key);
        try (Consumer<String, String> reader = readerOf(TOPIC + ".fraud-retry", TOPIC + ".fraud-dlt")) {
            kafka.send(TOPIC, key, event).get();
            assertThat(topicsReached(reader, key, 4)).containsExactlyInAnyOrder(TOPIC + ".fraud-retry",
                    TOPIC + ".fraud-retry", TOPIC + ".fraud-retry", TOPIC + ".fraud-dlt");
        }
        assertThat(jdbc.sql("select count(*) from processed_events where event_id = ?::uuid").param(key)
                .query(Long.class).single()).isZero();
    }

    private Consumer<String, String> readerOf(String... topics) {
        Consumer<String, String> reader = consumers.createConsumer("test-" + UUID.randomUUID(), "");
        reader.subscribe(List.of(topics));
        return reader;
    }

    private static List<String> topicsReached(Consumer<String, String> reader, String key, int expected) {
        List<String> found = new java.util.ArrayList<>();
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (found.size() < expected && System.nanoTime() < end) {
            for (ConsumerRecord<String, String> message : KafkaTestUtils.getRecords(reader, Duration.ofSeconds(1), 1)) {
                if (key.equals(message.key())) {
                    found.add(message.topic());
                }
            }
        }
        return found;
    }

    private int unread(Holder holder) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(getJson("/api/v1/notifications/unread-count", holder.authorization())
                .andReturn().getResponse().getContentAsString(), "$.unread");
    }
}
