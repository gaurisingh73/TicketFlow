package com.ticketflow.booking;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class BookingRepository {
    public record Event(long id, String title, String category, String venue, Instant eventTime,
                        int priceCents, long available, long total) {}
    public record Seat(long id, String number, String status) {}
    public record Booking(UUID id, UUID userId, long seatId, String idempotencyKey, int amountCents,
                          String paymentMode, String status, String refundStatus, Instant createdAt, Instant deadline) {}
    public record Audit(String action, Instant createdAt) {}
    public static final RowMapper<Booking> MAP = (r,n) -> new Booking(
        r.getObject("id",UUID.class), r.getObject("user_id",UUID.class), r.getLong("seat_id"),
        r.getString("idempotency_key"),r.getInt("amount_cents"),r.getString("payment_mode"),
        r.getString("status"),r.getString("refund_status"),
        r.getObject("created_at",OffsetDateTime.class).toInstant(), r.getObject("deadline",OffsetDateTime.class).toInstant());
    private final JdbcTemplate jdbc;
    public BookingRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Event> events() {
        return jdbc.query("""
            SELECT e.*, count(s.id) FILTER (WHERE s.status='AVAILABLE') available, count(s.id) total
            FROM events e LEFT JOIN seats s ON s.event_id=e.id GROUP BY e.id ORDER BY e.event_time
            """, (r,n)->new Event(r.getLong("id"),r.getString("title"),r.getString("category"),r.getString("venue"),
            r.getObject("event_time",OffsetDateTime.class).toInstant(),r.getInt("price_cents"),r.getLong("available"),r.getLong("total")));
    }
    public List<Seat> seats(long eventId) {
        return jdbc.query("SELECT id,seat_number,status FROM seats WHERE event_id=? ORDER BY id",
                (r,n)->new Seat(r.getLong(1),r.getString(2),r.getString(3)),eventId);
    }
    public List<Booking> byUser(UUID user) {
        return jdbc.query("SELECT * FROM bookings WHERE user_id=? ORDER BY created_at DESC LIMIT 100", MAP,user);
    }
    public Optional<Booking> byKey(UUID user, String key) {
        return jdbc.query("SELECT * FROM bookings WHERE user_id=? AND idempotency_key=?", MAP,user,key).stream().findFirst();
    }
    public Booking owned(UUID user, UUID id) {
        return jdbc.query("SELECT * FROM bookings WHERE id=? AND user_id=?", MAP,id,user).stream().findFirst()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Booking not found"));
    }
    public Booking byIdForUpdate(UUID id) {
        return jdbc.query("SELECT * FROM bookings WHERE id=? FOR UPDATE", MAP,id).stream().findFirst()
                .orElseThrow(()->new IllegalStateException("Unknown booking event: "+id));
    }
    public List<Audit> audit(UUID user, UUID booking) {
        owned(user,booking);
        return jdbc.query("SELECT action,created_at FROM audit_trail WHERE booking_id=? ORDER BY id",
                (r,n)->new Audit(r.getString(1),r.getObject(2,OffsetDateTime.class).toInstant()),booking);
    }
}
