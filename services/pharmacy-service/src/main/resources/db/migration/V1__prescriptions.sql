-- What a practitioner prescribed. The visit, the patient and the practitioner live in other services, so their IDs
-- have no foreign key: the visit was checked over gRPC when the prescription was written.
CREATE TABLE prescription (
    id              uuid         PRIMARY KEY,
    encounter_id    uuid         NOT NULL,
    patient_id      uuid         NOT NULL,
    practitioner_id uuid         NOT NULL,
    -- RxNorm, a drug with its strength and form, with its official text at that moment
    code            varchar(32)  NOT NULL,
    display         text         NOT NULL,
    dosage          varchar(500) NOT NULL,
    -- How much is handed out at once, such as 30 tablets
    quantity        integer      NOT NULL CHECK (quantity BETWEEN 1 AND 1000),
    -- How many days that lasts
    days_supply     integer      NOT NULL CHECK (days_supply BETWEEN 1 AND 365),
    -- How often it can be handed out again after the first time
    refills         integer      NOT NULL CHECK (refills BETWEEN 0 AND 12),
    times_dispensed integer      NOT NULL,
    -- Until when the patient has some of what was handed out. A refill that is fetched early is used after what is
    -- left, so it counts from the old end. Empty before the first time
    supply_until    timestamptz,
    status          varchar(16)  NOT NULL CHECK (status IN ('ACTIVE', 'COMPLETED', 'CANCELLED')),
    issued_at       timestamptz  NOT NULL,
    -- Why it was written although it must not be taken together with another drug of the patient
    override_reason varchar(500),
    cancel_reason   varchar(500),
    version         bigint       NOT NULL,
    created_at      timestamptz  NOT NULL,
    updated_at      timestamptz  NOT NULL,

    CONSTRAINT chk_prescription_cancel_reason CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)),
    -- The first time, and then once for each refill. Then it is completed
    CONSTRAINT chk_prescription_dispensed CHECK (times_dispensed BETWEEN 0 AND refills + 1),
    CONSTRAINT chk_prescription_completed CHECK ((status = 'COMPLETED') = (times_dispensed = refills + 1)),
    CONSTRAINT chk_prescription_supply CHECK ((supply_until IS NULL) = (times_dispensed = 0))
);

-- Nobody gets the same drug from two prescriptions at once
CREATE UNIQUE INDEX uq_prescription_active ON prescription (patient_id, code) WHERE status = 'ACTIVE';

-- "Newest first" for one patient
CREATE INDEX idx_prescription_patient ON prescription (patient_id, issued_at DESC, id DESC);

-- What a patient still takes although nothing is left to hand out. uq_prescription_active finds the rest
CREATE INDEX idx_prescription_supply ON prescription (patient_id, supply_until) WHERE status = 'COMPLETED';

-- Each time a pharmacist handed a prescription out. Never changed.
CREATE TABLE dispense (
    id              uuid        PRIMARY KEY,
    prescription_id uuid        NOT NULL REFERENCES prescription (id),
    -- 1 is the first time, everything after it is a refill
    number          integer     NOT NULL CHECK (number >= 1),
    quantity        integer     NOT NULL CHECK (quantity BETWEEN 1 AND 1000),
    -- Chosen by the caller, so that a request that arrives twice hands out once
    idempotency_key uuid        NOT NULL,
    dispensed_at    timestamptz NOT NULL,
    created_at      timestamptz NOT NULL,

    CONSTRAINT uq_dispense_number UNIQUE (prescription_id, number),
    CONSTRAINT uq_dispense_idempotency_key UNIQUE (prescription_id, idempotency_key)
);
