package com.ticketflow.common;

import java.util.concurrent.TimeUnit;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String,String> kafka;
    private final TransactionTemplate tx;
    public OutboxPublisher(JdbcTemplate jdbc, KafkaTemplate<String,String> kafka, PlatformTransactionManager manager) {
        this.jdbc = jdbc; this.kafka = kafka; this.tx = new TransactionTemplate(manager);
    }
    record Pending(UUID eventId, UUID bookingId, String payload) {}

    @Scheduled(fixedDelayString = "${ticketflow.outbox.interval-ms:150}")
    public void publish() {
        try {
            tx.executeWithoutResult(status -> {
                var rows = jdbc.query("""
                    SELECT event_id, booking_id, payload FROM outbox
                    WHERE published_at IS NULL ORDER BY sequence_id LIMIT 50 FOR UPDATE SKIP LOCKED
                    """, (rs, n) -> new Pending(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)));
                // One worker owns each selected row. A crash after the Kafka ack can duplicate delivery,
                // so consumers insert the event ID into their own inbox in their business transaction.
                for (Pending row : rows) {
                    try { kafka.send(EventStore.TOPIC, row.bookingId().toString(), row.payload()).get(8, TimeUnit.SECONDS); }
                    catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
                    catch (Exception e) { throw new IllegalStateException("Kafka publish not acknowledged", e); }
                    jdbc.update("UPDATE outbox SET published_at = now() WHERE event_id = ?", row.eventId());
                }
            });
        } catch (RuntimeException e) { log.warn("Outbox will retry: {}", e.getMessage()); }
    }
}
