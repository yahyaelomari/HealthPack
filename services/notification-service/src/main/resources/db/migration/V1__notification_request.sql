-- One row per message somebody should get, from the moment it is accepted until it is sent or given up.
CREATE TABLE notification_request (
    id              uuid PRIMARY KEY,
    -- RabbitMQ can deliver a command twice. The second copy has the same key and is refused here.
    dedupe_key      varchar(200) NOT NULL,
    recipient_type  varchar(16)  NOT NULL,
    -- A patient in patient-service's own database, so no foreign key. The address is looked up when sending.
    recipient_id    uuid         NOT NULL,
    template        varchar(50)  NOT NULL,
    priority        varchar(16)  NOT NULL,
    variables       jsonb        NOT NULL,
    status          varchar(16)  NOT NULL,
    next_attempt_at timestamptz  NOT NULL,
    -- Nobody wants a reminder after the appointment
    expires_at      timestamptz,
    correlation_id  varchar(64),
    version         bigint       NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT uk_notification_request_dedupe_key UNIQUE (dedupe_key)
);

-- The sweep reads what is due. Finished rows, soon nearly all of them, are not in this index.
CREATE INDEX idx_notification_request_due ON notification_request (next_attempt_at) WHERE status = 'PENDING';
-- The administrator's list, newest first, with and without a status
CREATE INDEX idx_notification_request_status ON notification_request (status, created_at, id);
CREATE INDEX idx_notification_request_created ON notification_request (created_at, id);

-- Only for people who changed something. Everyone else has the defaults from the settings.
CREATE TABLE notification_preference (
    recipient_id  uuid PRIMARY KEY,
    email_enabled boolean     NOT NULL,
    quiet_start   time,
    quiet_end     time,
    time_zone     varchar(64) NOT NULL,
    version       bigint      NOT NULL DEFAULT 0,
    updated_at    timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT chk_quiet_hours_complete CHECK ((quiet_start IS NULL) = (quiet_end IS NULL))
);
