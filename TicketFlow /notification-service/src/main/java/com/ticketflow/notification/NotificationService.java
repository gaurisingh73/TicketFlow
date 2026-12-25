package com.ticketflow.notification;
import com.ticketflow.common.EventStore;
import com.ticketflow.common.SagaEvent;
import java.util.*;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class NotificationService {
    private static final Logger log=LoggerFactory.getLogger(NotificationService.class);
    private final EventStore events;
    private final JdbcTemplate jdbc;
    public NotificationService(EventStore events,JdbcTemplate jdbc){this.events=events;this.jdbc=jdbc;}
    public record Notification(UUID id,UUID bookingId,String kind,String message,Instant createdAt){}
    @Transactional
    public void receive(SagaEvent event){
        if(!events.firstDelivery(event))return;
        String message=switch(event.kind()){
            case BOOKING_CONFIRMED -> "Your ticket is confirmed. See you at the event!";
            case BOOKING_FAILED -> "Payment was declined. Your seat has been released.";
            case BOOKING_EXPIRED -> "Your reservation expired. You can book again.";
            case PAYMENT_REFUNDED -> "Your late payment has been refunded (simulation).";
            default -> throw new IllegalArgumentException("Unexpected notification type");
        };
        jdbc.update("INSERT INTO notifications(id,booking_id,user_id,kind,message) VALUES (?,?,?,?,?) ON CONFLICT(booking_id,kind) DO NOTHING",
            event.eventId(),event.bookingId(),event.userId(),event.kind().name(),message);
        log.info("In-app notification stored for booking {}: {}",event.bookingId(),event.kind());
    }
    public List<Notification> list(UUID user){
        return jdbc.query("SELECT id,booking_id,kind,message,created_at FROM notifications WHERE user_id=? ORDER BY created_at DESC LIMIT 100",
            (r,n)->new Notification(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3),r.getString(4),
            r.getObject(5,OffsetDateTime.class).toInstant()),user);
    }
}
