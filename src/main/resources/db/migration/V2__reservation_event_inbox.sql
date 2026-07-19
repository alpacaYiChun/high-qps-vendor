CREATE TABLE reservation_event_inbox (
    event_id VARCHAR(180) PRIMARY KEY,
    request_id VARCHAR(80) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_reservation_event_request UNIQUE (request_id)
);

CREATE INDEX idx_reservation_event_received_at
    ON reservation_event_inbox(received_at);
