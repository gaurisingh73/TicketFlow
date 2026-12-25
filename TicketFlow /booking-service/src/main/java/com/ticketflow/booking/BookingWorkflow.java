package com.ticketflow.booking;
import com.ticketflow.common.EventStore;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class BookingWorkflow {
    private final BookingTransactions tx;
    private final EventStore events;
    public BookingWorkflow(BookingTransactions tx,EventStore events){this.tx=tx;this.events=events;}
    @KafkaListener(topics=EventStore.TOPIC)
    public void onEvent(String payload) {
        var event=events.decode(payload);
        switch(event.kind()) {
            case PAYMENT_SUCCEEDED,PAYMENT_DECLINED,PAYMENT_REFUNDED -> tx.acceptPayment(event);
            default -> { }
        }
    }
    @Scheduled(fixedDelay=1000)
    public void expire(){tx.expireDue();}
}
