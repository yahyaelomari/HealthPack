-- What insurers pay of an invoice. The patient owes the rest
ALTER TABLE invoice ADD COLUMN covered_amount bigint NOT NULL DEFAULT 0 CHECK (covered_amount >= 0);

-- One attempt to pay an invoice at Stripe, and how far it got. This row is the whole state of the payment saga, so any
-- copy of the service can go on with it after a crash. See docs/adr/0018-payment-saga.md
CREATE TABLE payment (
    id                uuid         PRIMARY KEY,
    invoice_id        uuid         NOT NULL REFERENCES invoice (id),
    status            varchar(16)  NOT NULL
        CHECK (status IN ('STARTED', 'WAITING', 'PAID', 'EXPIRED', 'REFUNDING', 'REFUNDED', 'FAILED')),
    -- What the patient owed when the payment started, in whole cents
    amount            bigint       NOT NULL CHECK (amount > 0),
    currency          varchar(3)   NOT NULL,
    -- Stripe's names for its page and for the money. Null until Stripe has told us
    session_id        varchar(255) CONSTRAINT uq_payment_session UNIQUE,
    page_url          text,
    payment_intent_id varchar(255),
    started_at        timestamptz  NOT NULL,
    -- When we learned that the money arrived. It stays when the money goes back
    paid_at           timestamptz,
    -- How often Stripe gave no clear answer about the step the payment is at
    tries             integer      NOT NULL,
    next_check_at     timestamptz,
    version           bigint       NOT NULL,

    -- A payment that isn't finished always has a time when somebody looks at it again
    CONSTRAINT chk_payment_next_check
        CHECK ((status IN ('STARTED', 'WAITING', 'REFUNDING')) = (next_check_at IS NOT NULL)),
    CONSTRAINT chk_payment_waiting CHECK (status <> 'WAITING' OR num_nulls(session_id, page_url) = 0),
    CONSTRAINT chk_payment_money
        CHECK (status NOT IN ('PAID', 'REFUNDING', 'REFUNDED') OR num_nulls(paid_at, payment_intent_id) = 0)
);

-- A second click must not open a second page, and nobody pays an invoice twice
CREATE UNIQUE INDEX uq_payment_open ON payment (invoice_id) WHERE status IN ('STARTED', 'WAITING');
CREATE UNIQUE INDEX uq_payment_paid ON payment (invoice_id) WHERE status = 'PAID';

CREATE INDEX idx_payment_invoice ON payment (invoice_id, started_at DESC, id DESC);
CREATE INDEX idx_payment_status ON payment (status, started_at DESC, id DESC);
CREATE INDEX idx_payment_newest ON payment (started_at DESC, id DESC);
CREATE INDEX idx_payment_next_check ON payment (next_check_at) WHERE next_check_at IS NOT NULL;

-- Stripe sends an event again when it isn't sure that we got it. Each one counts once, for ever
CREATE TABLE stripe_event (
    id          varchar(255) PRIMARY KEY,
    type        varchar(100) NOT NULL,
    received_at timestamptz  NOT NULL DEFAULT now()
);

-- A request to an insurer to pay an invoice, or a part of it
CREATE TABLE claim (
    id             uuid         PRIMARY KEY,
    invoice_id     uuid         NOT NULL REFERENCES invoice (id),
    status         varchar(16)  NOT NULL CHECK (status IN ('OPEN', 'ACCEPTED', 'DENIED')),
    insurer        varchar(200) NOT NULL,
    -- Personal: it is in no log and in no fact
    member_number  varchar(64)  NOT NULL,
    covered_amount bigint       CHECK (covered_amount > 0),
    reason         varchar(500),
    submitted_at   timestamptz  NOT NULL,
    answered_at    timestamptz,
    version        bigint       NOT NULL,

    CONSTRAINT chk_claim_answered CHECK ((status = 'OPEN') = (answered_at IS NULL)),
    CONSTRAINT chk_claim_covered CHECK ((status = 'ACCEPTED') = (covered_amount IS NOT NULL))
);

-- Two insurers must not be asked for the same money at the same time
CREATE UNIQUE INDEX uq_claim_open ON claim (invoice_id) WHERE status = 'OPEN';
CREATE INDEX idx_claim_invoice ON claim (invoice_id, submitted_at DESC, id DESC);
