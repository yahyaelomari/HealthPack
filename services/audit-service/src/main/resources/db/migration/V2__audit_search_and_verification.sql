-- The ways to look something up
CREATE INDEX idx_audit_entry_patient ON audit_entry (patient_id, position);
CREATE INDEX idx_audit_entry_actor ON audit_entry (actor, position);
CREATE INDEX idx_audit_entry_type ON audit_entry (type, position);
CREATE INDEX idx_audit_entry_occurred_at ON audit_entry (occurred_at);

-- What each check of the chain found
CREATE TABLE chain_verification (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    checked_at timestamptz NOT NULL,
    entries    bigint      NOT NULL,
    last_hash  varchar(64) NOT NULL,
    broken_at  bigint,
    problem    text
);

-- Which copy of this service runs a scheduled job at the moment
CREATE TABLE shedlock (
    name       varchar(64)  PRIMARY KEY,
    lock_until timestamp    NOT NULL,
    locked_at  timestamp    NOT NULL,
    locked_by  varchar(255) NOT NULL
);
