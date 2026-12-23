-- Messages that wait to be sent to RabbitMQ. Each is written in the same transaction as the change it is
-- about, and deleted once RabbitMQ has confirmed it. See docs/adr/0008-transactional-outbox.md
CREATE TABLE outbox_message (
    position       bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id             uuid         NOT NULL,
    queue          varchar(100) NOT NULL,
    type           varchar(100) NOT NULL,
    data           jsonb        NOT NULL,
    correlation_id varchar(64),
    created_at     timestamptz  NOT NULL DEFAULT now()
);

-- Which copy of this service runs a scheduled job at the moment
CREATE TABLE shedlock (
    name       varchar(64)  PRIMARY KEY,
    lock_until timestamp    NOT NULL,
    locked_at  timestamp    NOT NULL,
    locked_by  varchar(255) NOT NULL
);
