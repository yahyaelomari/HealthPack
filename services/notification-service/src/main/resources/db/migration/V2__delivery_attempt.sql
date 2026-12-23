ALTER TABLE notification_request ADD COLUMN attempts int NOT NULL DEFAULT 0;

-- Every try to send something, for the question "why did this patient hear nothing?"
CREATE TABLE delivery_attempt (
    id           uuid PRIMARY KEY,
    request_id   uuid         NOT NULL REFERENCES notification_request (id) ON DELETE CASCADE,
    channel      varchar(16)  NOT NULL,
    successful   boolean      NOT NULL,
    -- The kind of failure only. The full text can hold the patient's address.
    problem      varchar(100),
    attempted_at timestamptz  NOT NULL,

    CONSTRAINT chk_delivery_attempt_problem CHECK (successful = (problem IS NULL))
);

CREATE INDEX idx_delivery_attempt_request ON delivery_attempt (request_id);

-- Which copy of this service runs a scheduled job at the moment
CREATE TABLE shedlock (
    name       varchar(64)  PRIMARY KEY,
    lock_until timestamp    NOT NULL,
    locked_at  timestamp    NOT NULL,
    locked_by  varchar(255) NOT NULL
);
