package com.ticketflow.booking;

import com.ticketflow.common.EventStore;
import com.ticketflow.common.SagaEvent;
import com.ticketflow.common.SagaEvent.Kind;
import com.ticketflow.booking.BookingRepository.Booking;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BookingTransactions {
    private static final Logger log = LoggerFactory.getLogger(BookingTransactions.class);
    private final BookingRepository repo;
    private final JdbcTemplate jdbc;
    private final EventStore events;
    private final MeterRegistry metrics;
    private final int holdSeconds;
    public BookingTransactions(BookingRepository repo, JdbcTemplate jdbc, EventStore events, MeterRegistry metrics,
            @Value("${ticketflow.reservation-seconds:300}") int holdSeconds) {
        if (holdSeconds < 1 || holdSeconds > 3600) throw new IllegalArgumentException("Invalid reservation seconds");
        this.repo=repo; this.jdbc=jdbc; this.events=events; this.metrics=metrics; this.holdSeconds=holdSeconds;
    }

    record SeatPrice(String state, int amount) {}
    static Booking replay(Booking previous, long seat, String mode) {
        if (previous.seatId()!=seat || !previous.paymentMode().equals(mode))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Idempotency key was used for a different request");
        return previous;
    }

    @Transactional
    public Booking reserve(UUID user, long seat, String key, String mode) {
        var prior=repo.byKey(user,key);
        if (prior.isPresent()) return replay(prior.get(),seat,mode);

        // Row-level lock is authoritative. A stale Redis mutex cannot bypass this transaction.
        var info=jdbc.query("""
            SELECT s.status, e.price_cents FROM seats s JOIN events e ON e.id=s.event_id
            WHERE s.id=? AND e.event_time>now() FOR UPDATE OF s
            """,(r,n)->new SeatPrice(r.getString(1),r.getInt(2)),seat).stream().findFirst()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Seat or active event not found"));
        // Another request with the same key may have completed while we waited for the seat.
        prior=repo.byKey(user,key);
        if (prior.isPresent()) return replay(prior.get(),seat,mode);
        if (!info.state().equals("AVAILABLE")) {
            metrics.counter("ticketflow.booking.conflicts").increment();
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Seat is already reserved or booked");
        }
        UUID id=UUID.randomUUID();
        Instant deadline=jdbc.queryForObject("SELECT clock_timestamp() + (? * interval '1 second')",
                OffsetDateTime.class,holdSeconds).toInstant();
        int inserted=jdbc.update("""
            INSERT INTO bookings(id,user_id,seat_id,idempotency_key,amount_cents,payment_mode,status,deadline)
            VALUES (?,?,?,?,?,?,'PENDING',?) ON CONFLICT(user_id,idempotency_key) DO NOTHING
            """,id,user,seat,key,info.amount(),mode,OffsetDateTime.ofInstant(deadline,ZoneOffset.UTC));
        if (inserted==0) return replay(repo.byKey(user,key).orElseThrow(),seat,mode);
        int claimed=jdbc.update("UPDATE seats SET status='LOCKED',booking_id=? WHERE id=? AND status='AVAILABLE'",id,seat);
        if(claimed!=1) throw new IllegalStateException("Lost seat claim");
        var b=repo.owned(user,id);
        emit(b,Kind.BOOKING_REQUESTED);
        audit(id,"RESERVED");
        metrics.counter("ticketflow.booking.reserved").increment();
        return b;
    }

    @Transactional
    public void acceptPayment(SagaEvent event) {
        if (!events.firstDelivery(event)) return;
        Booking b=repo.byIdForUpdate(event.bookingId());
        if (!b.userId().equals(event.userId()) || b.seatId()!=event.seatId() || b.amountCents()!=event.amountCents())
            throw new IllegalStateException("Payment event does not match booking");
        switch(event.kind()) {
            case PAYMENT_SUCCEEDED -> {
                if(b.status().equals("PENDING")) {
                    Instant now=jdbc.queryForObject("SELECT clock_timestamp()",OffsetDateTime.class).toInstant();
                    if(!now.isBefore(b.deadline())) {
                        terminate(b,"EXPIRED",Kind.BOOKING_EXPIRED);
                        refund(b);
                    } else {
                        int changed=jdbc.update("UPDATE seats SET status='BOOKED' WHERE id=? AND booking_id=? AND status='LOCKED'",b.seatId(),b.id());
                        if(changed!=1) throw new IllegalStateException("Seat owner mismatch");
                        jdbc.update("UPDATE bookings SET status='CONFIRMED' WHERE id=?",b.id());
                        audit(b.id(),"CONFIRMED");
                        emit(b,Kind.BOOKING_CONFIRMED);
                        metrics.counter("ticketflow.booking.confirmed").increment();
                    }
                } else if(b.status().equals("EXPIRED") || b.status().equals("FAILED")) refund(b);
            }
            case PAYMENT_DECLINED -> { if(b.status().equals("PENDING")) terminate(b,"FAILED",Kind.BOOKING_FAILED); }
            case PAYMENT_REFUNDED -> {
                if(b.refundStatus().equals("REQUESTED")) {
                    jdbc.update("UPDATE bookings SET refund_status='REFUNDED' WHERE id=?",b.id());
                    audit(b.id(),"PAYMENT_REFUNDED");
                }
            }
            default -> throw new IllegalArgumentException("Unexpected payment event");
        }
    }

    @Transactional
    public void expireDue() {
        var due=jdbc.query("""
            SELECT * FROM bookings WHERE status='PENDING' AND deadline<=clock_timestamp()
            ORDER BY deadline LIMIT 100 FOR UPDATE SKIP LOCKED
            """,BookingRepository.MAP);
        for(Booking b:due) terminate(b,"EXPIRED",Kind.BOOKING_EXPIRED);
    }

    private void terminate(Booking b,String state,Kind kind) {
        // Only release seats still belonging to this booking, never another user's seat.
        int released=jdbc.update("UPDATE seats SET status='AVAILABLE',booking_id=NULL WHERE id=? AND booking_id=? AND status='LOCKED'",b.seatId(),b.id());
        if(released!=1) throw new IllegalStateException("Cannot compensate seat ownership");
        jdbc.update("UPDATE bookings SET status=? WHERE id=?",state,b.id());
        audit(b.id(),state);
        emit(b,kind);
        metrics.counter("ticketflow.booking.terminal","status",state.toLowerCase(Locale.ROOT)).increment();
    }
    private void refund(Booking b) {
        if(jdbc.update("UPDATE bookings SET refund_status='REQUESTED' WHERE id=? AND refund_status='NONE'",b.id())==1) {
            emit(b,Kind.REFUND_REQUESTED); audit(b.id(),"REFUND_REQUESTED");
        }
    }
    private void emit(Booking b,Kind kind) {
        events.emit(SagaEvent.create(kind,b.id(),b.userId(),b.seatId(),b.amountCents(),b.paymentMode(),b.deadline()));
    }
    private void audit(UUID id,String action) {
        jdbc.update("INSERT INTO audit_trail(booking_id,action) VALUES (?,?)",id,action);
        log.info("Booking {} transitioned: {}",id,action);
    }
}
