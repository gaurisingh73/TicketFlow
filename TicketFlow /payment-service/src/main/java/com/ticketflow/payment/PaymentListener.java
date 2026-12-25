package com.ticketflow.payment;
import com.ticketflow.common.EventStore;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class PaymentListener {
    private final PaymentService payments;
    private final EventStore events;
    public PaymentListener(PaymentService payments,EventStore events){this.payments=payments;this.events=events;}
    @KafkaListener(topics=EventStore.TOPIC)
    public void onEvent(String payload) {
        var event=events.decode(payload);
        switch(event.kind()) {
            case BOOKING_REQUESTED -> payments.process(event);
            case REFUND_REQUESTED -> payments.refund(event);
            default -> { }
        }
    }
}
