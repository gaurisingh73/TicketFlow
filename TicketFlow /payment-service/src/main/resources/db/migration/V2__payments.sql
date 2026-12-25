CREATE TABLE payments (
    booking_id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    amount_cents INT NOT NULL CHECK(amount_cents > 0),
    status VARCHAR(12) NOT NULL CHECK(status IN ('SUCCEEDED','DECLINED','REFUNDED')),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
