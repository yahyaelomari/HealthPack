-- What a practitioner asked the laboratory to measure. The visit, the patient and the practitioner live in other
-- services, so their IDs have no foreign key: the visit was checked over gRPC when the order was placed.
CREATE TABLE lab_order (
    id              uuid         PRIMARY KEY,
    encounter_id    uuid         NOT NULL,
    patient_id      uuid         NOT NULL,
    practitioner_id uuid         NOT NULL,
    -- LOINC, a panel or a single test, with its official text at that moment
    code            varchar(32)  NOT NULL,
    display         text         NOT NULL,
    priority        varchar(16)  NOT NULL CHECK (priority IN ('ROUTINE', 'URGENT', 'STAT')),
    status          varchar(16)  NOT NULL CHECK (status IN ('ORDERED', 'RESULTED', 'CANCELLED')),
    ordered_at      timestamptz  NOT NULL,
    cancel_reason   varchar(500),
    version         bigint       NOT NULL,
    created_at      timestamptz  NOT NULL,
    updated_at      timestamptz  NOT NULL,

    CONSTRAINT chk_lab_order_cancel_reason CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL))
);

-- The same test can't wait twice in one visit, so a double click doesn't take blood twice
CREATE UNIQUE INDEX uq_lab_order_waiting ON lab_order (encounter_id, code) WHERE status = 'ORDERED';

-- "Newest first" for one patient
CREATE INDEX idx_lab_order_patient ON lab_order (patient_id, ordered_at DESC, id DESC);
