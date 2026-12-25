package com.ticketflow.notification;
import com.ticketflow.common.EventStore;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
@Component
public class NotificationListener {
    private final NotificationService service;
    private final EventStore events;
    public NotificationListener(NotificationService service,EventStore events){this.service=service;this.events=events;}
    @KafkaListener(topics=EventStore.TOPIC)
    public void listen(String payload) {
        var event=events.decode(payload);
        switch(event.kind()) {
            case BOOKING_CONFIRMED,BOOKING_FAILED,BOOKING_EXPIRED,PAYMENT_REFUNDED -> service.receive(event);
            default -> {}
        }
    }
}
