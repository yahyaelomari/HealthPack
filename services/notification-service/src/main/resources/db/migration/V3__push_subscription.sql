-- A browser in which a patient has allowed messages
CREATE TABLE push_subscription (
    id         uuid PRIMARY KEY,
    -- A patient in patient-service's own database, so no foreign key
    patient_id uuid          NOT NULL,
    -- The address of this one browser at its maker's push service
    endpoint   varchar(2000) NOT NULL,
    -- The browser's keys. Only that browser can read what is encrypted with them.
    p256dh     varchar(100)  NOT NULL,
    auth       varchar(50)   NOT NULL,
    created_at timestamptz   NOT NULL,

    -- One browser belongs to one patient: the one who used it last
    CONSTRAINT uk_push_subscription_endpoint UNIQUE (endpoint)
);

CREATE INDEX idx_push_subscription_patient ON push_subscription (patient_id, created_at);
