-- One value that the laboratory measured for an order.
CREATE TABLE lab_result (
    id             uuid        PRIMARY KEY,
    lab_order_id   uuid        NOT NULL REFERENCES lab_order (id) ON DELETE CASCADE,
    -- LOINC, with its official text at that moment
    code           varchar(32) NOT NULL,
    display        text        NOT NULL,
    value          numeric     NOT NULL,
    unit           varchar(32) NOT NULL,
    -- What is normal for this patient, as the laboratory sees it. One side can be open, as in "below 5.7"
    reference_low  numeric,
    reference_high numeric,
    measured_at    timestamptz NOT NULL,
    created_at     timestamptz NOT NULL,

    CONSTRAINT uq_lab_result UNIQUE (lab_order_id, code),
    CONSTRAINT chk_lab_result_range CHECK (reference_low <= reference_high)
);

-- Messages that are already in the record. A laboratory sends one again when our answer got lost on the way.
CREATE TABLE received_message (
    sender      varchar(255) NOT NULL,
    control_id  varchar(199) NOT NULL,
    received_at timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (sender, control_id)
);

-- The laboratory's list of work
CREATE INDEX idx_lab_order_waiting ON lab_order (ordered_at) WHERE status = 'ORDERED';
