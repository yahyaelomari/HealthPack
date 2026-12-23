-- What the clinic charges for. Invented prices, in whole cents: a number with a decimal point can't be trusted with
-- money. The codes are our own, because the usual ones (CPT) belong to the American Medical Association.
CREATE TABLE price (
    code        varchar(32) PRIMARY KEY,
    description text        NOT NULL,
    unit_amount bigint      NOT NULL CHECK (unit_amount > 0),
    currency    varchar(3)  NOT NULL,
    -- A finished visit of this type gets this price by itself, so there can only be one for each type
    visit_type  varchar(16) UNIQUE CHECK (visit_type IN ('AMBULATORY', 'EMERGENCY', 'INPATIENT', 'VIRTUAL'))
);

INSERT INTO price (code, description, unit_amount, currency, visit_type) VALUES
    ('VISIT-AMB',  'Visit at the clinic',            6500, 'EUR', 'AMBULATORY'),
    ('VISIT-EMR',  'Emergency visit',               19000, 'EUR', 'EMERGENCY'),
    ('VISIT-INP',  'Stay at the clinic, for a day', 42000, 'EUR', 'INPATIENT'),
    ('VISIT-VIR',  'Video visit',                    4500, 'EUR', 'VIRTUAL'),
    ('LAB-DRAW',   'Taking a blood sample',          1200, 'EUR', NULL),
    ('LAB-BASIC',  'Basic blood test',               2800, 'EUR', NULL),
    ('LAB-FULL',   'Full blood test',                5400, 'EUR', NULL),
    ('LAB-URINE',  'Urine test',                     1500, 'EUR', NULL),
    ('IMG-XRAY',   'X-ray of one part of the body',  7800, 'EUR', NULL),
    ('IMG-ULTRA',  'Ultrasound',                     9600, 'EUR', NULL),
    ('ECG',        'Recording of the heartbeat',     4200, 'EUR', NULL),
    ('INJECTION',  'Injection',                      1800, 'EUR', NULL),
    ('VACCINE',    'Vaccination',                    3500, 'EUR', NULL),
    ('WOUND-CARE', 'Cleaning and dressing a wound',  3900, 'EUR', NULL),
    ('REPORT',     'Written medical report',         2500, 'EUR', NULL);

-- What a patient has to pay for one visit. The visit and the patient live in other services, so their IDs have no
-- foreign key: clinical-service was asked over gRPC.
CREATE TABLE invoice (
    id           uuid        PRIMARY KEY,
    -- The same fact can arrive twice, and at two copies of this service at once. A visit is still charged once
    encounter_id uuid        NOT NULL CONSTRAINT uq_invoice_encounter UNIQUE,
    patient_id   uuid        NOT NULL,
    status       varchar(16) NOT NULL CHECK (status IN ('DRAFT', 'ISSUED', 'PAID', 'VOID')),
    -- Of all its lines. They have no column for it, so they can't differ
    currency     varchar(3)  NOT NULL,
    -- These three come together when the invoice is issued, and stay when it is void later
    number       varchar(16) CONSTRAINT uq_invoice_number UNIQUE,
    issued_on    date,
    due_on       date,
    void_reason  varchar(500),
    version      bigint      NOT NULL,
    created_at   timestamptz NOT NULL,
    updated_at   timestamptz NOT NULL,

    CONSTRAINT chk_invoice_issued CHECK (num_nulls(number, issued_on, due_on) IN (0, 3)),
    CONSTRAINT chk_invoice_number CHECK (status = 'VOID' OR (status = 'DRAFT') = (number IS NULL)),
    CONSTRAINT chk_invoice_void_reason CHECK ((status = 'VOID') = (void_reason IS NOT NULL))
);

-- "Newest first": of one patient, of one status (an administrator looks for drafts), and of all
CREATE INDEX idx_invoice_patient ON invoice (patient_id, created_at DESC, id DESC);
CREATE INDEX idx_invoice_status ON invoice (status, created_at DESC, id DESC);
CREATE INDEX idx_invoice_newest ON invoice (created_at DESC, id DESC);

-- One thing on an invoice. Its text and price are copies: when the price list changes, no invoice does.
CREATE TABLE invoice_line (
    id          uuid        PRIMARY KEY,
    invoice_id  uuid        NOT NULL REFERENCES invoice (id),
    code        varchar(32) NOT NULL,
    description text        NOT NULL,
    unit_amount bigint      NOT NULL CHECK (unit_amount > 0),
    quantity    integer     NOT NULL CHECK (quantity BETWEEN 1 AND 999),
    created_at  timestamptz NOT NULL
);

CREATE INDEX idx_invoice_line_invoice ON invoice_line (invoice_id);

-- The last invoice number of each year. A sequence would be quicker, but it leaves a gap when a transaction fails
-- after taking a number. This row is part of the transaction: the number is taken back together with everything else.
CREATE TABLE invoice_counter (
    year        integer PRIMARY KEY,
    last_number integer NOT NULL
);
