package com.ticketflow.common;

import java.time.Instant;
import java.util.UUID;

public record SagaEvent(UUID eventId, Kind kind, UUID bookingId, UUID userId,
                        long seatId, int amountCents, String paymentMode, Instant deadline,
                        Instant occurredAt) {
    public enum Kind {
        BOOKING_REQUESTED, PAYMENT_SUCCEEDED, PAYMENT_DECLINED,
        BOOKING_CONFIRMED, BOOKING_FAILED, BOOKING_EXPIRED,
        REFUND_REQUESTED, PAYMENT_REFUNDED
    }
    public static SagaEvent create(Kind kind, UUID booking, UUID user, long seat,
                                   int amount, String mode, Instant deadline) {
        return new SagaEvent(UUID.randomUUID(), kind, booking, user, seat, amount, mode, deadline, Instant.now());
    }
    public SagaEvent next(Kind kind) {
        return create(kind, bookingId, userId, seatId, amountCents, paymentMode, deadline);
    }
}
