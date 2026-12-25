package com.ticketflow.payment;

import com.ticketflow.common.EventStore;
import com.ticketflow.common.SagaEvent;
import com.ticketflow.common.SagaEvent.Kind;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.OffsetDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deterministic simulator, not a real payment gateway.
 * Booking ID is the business idempotency key; no money or card data is collected.
 */
@Service
public class PaymentService {
    private static final Logger log=LoggerFactory.getLogger(PaymentService.class);
    private final JdbcTemplate jdbc;
    private final EventStore events;
    private final MeterRegistry metrics;
    public PaymentService(JdbcTemplate jdbc,EventStore events,MeterRegistry metrics){
        this.jdbc=jdbc;this.events=events;this.metrics=metrics;
    }
    @Transactional
    public void process(SagaEvent event) {
        if(!events.firstDelivery(event)) return;
        boolean approved="APPROVE".equals(event.paymentMode())
                && jdbc.queryForObject("SELECT clock_timestamp()",OffsetDateTime.class).toInstant().isBefore(event.deadline());
        String state=approved?"SUCCEEDED":"DECLINED";
        int created=jdbc.update("""
            INSERT INTO payments(booking_id,user_id,amount_cents,status)
            VALUES (?,?,?,?) ON CONFLICT(booking_id) DO NOTHING
            """,event.bookingId(),event.userId(),event.amountCents(),state);
        if(created==1) {
            events.emit(event.next(approved?Kind.PAYMENT_SUCCEEDED:Kind.PAYMENT_DECLINED));
            metrics.counter("ticketflow.payment.processed","status",state.toLowerCase()).increment();
            log.info("Payment simulation for booking {}: {}",event.bookingId(),state);
        }
    }
    @Transactional
    public void refund(SagaEvent event) {
        if(!events.firstDelivery(event)) return;
        // The success event is emitted only after payment is persisted.
        int updated=jdbc.update("""
            UPDATE payments SET status='REFUNDED',updated_at=now()
            WHERE booking_id=? AND user_id=? AND amount_cents=? AND status='SUCCEEDED'
            """,event.bookingId(),event.userId(),event.amountCents());
        if(updated==1) {
            events.emit(event.next(Kind.PAYMENT_REFUNDED));
            metrics.counter("ticketflow.payment.refunded").increment();
            log.info("Simulated refund for booking {}",event.bookingId());
        } else {
            String state=jdbc.queryForObject("SELECT status FROM payments WHERE booking_id=?",String.class,event.bookingId());
            if(!"REFUNDED".equals(state)) throw new IllegalStateException("Refund requested for non-successful payment");
        }
    }
}
