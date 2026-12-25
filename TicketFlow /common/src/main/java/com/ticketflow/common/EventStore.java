package com.ticketflow.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Call only inside the same local transaction as the business change. */
public class EventStore {
    public static final String TOPIC = "ticketflow.events.v1";
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public EventStore(JdbcTemplate jdbc, ObjectMapper mapper) { this.jdbc = jdbc; this.mapper = mapper; }

    @Transactional(propagation = Propagation.MANDATORY)
    public void emit(SagaEvent event) {
        try {
            jdbc.update("INSERT INTO outbox(event_id, booking_id, payload) VALUES (?, ?, ?)",
                    event.eventId(), event.bookingId(), mapper.writeValueAsString(event));
        } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstDelivery(SagaEvent event) {
        return jdbc.update("INSERT INTO inbox(event_id) VALUES (?) ON CONFLICT DO NOTHING", event.eventId()) == 1;
    }

    public SagaEvent decode(String payload) {
        try { return mapper.readValue(payload, SagaEvent.class); }
        catch (JsonProcessingException e) { throw new IllegalArgumentException("Invalid saga event", e); }
    }
}
