-- What a service that uses the outbox puts in its own migration
CREATE TABLE outbox_message (
    position       bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id             uuid         NOT NULL,
    queue          varchar(100) NOT NULL,
    type           varchar(100) NOT NULL,
    data           jsonb        NOT NULL,
    correlation_id varchar(64),
    created_at     timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE outbox_event (
    position   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    topic      varchar(100) NOT NULL,
    subject    uuid         NOT NULL,
    event      jsonb        NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE shedlock (
    name       varchar(64)  PRIMARY KEY,
    lock_until timestamp    NOT NULL,
    locked_at  timestamp    NOT NULL,
    locked_by  varchar(255) NOT NULL
);
