-- Every fact that any service published, once, in the order it was read here. Each row has a hash over itself
-- and the hash of the row before it, so a row that is changed, removed or slipped in breaks the chain.
-- See docs/adr/0013-audit-chain.md
CREATE TABLE audit_entry (
    position       bigint      PRIMARY KEY,
    event_id       uuid        NOT NULL,
    source         text        NOT NULL,
    type           text        NOT NULL,
    subject        uuid        NOT NULL,
    patient_id     uuid,
    actor          text,
    correlation_id text,
    occurred_at    timestamptz NOT NULL,
    recorded_at    timestamptz NOT NULL,
    -- Exactly as it was read. Not jsonb, which reorders it, because the hash is over this text
    event          text        NOT NULL,
    previous_hash  varchar(64) NOT NULL,
    hash           varchar(64) NOT NULL,
    -- Kafka can deliver a fact twice
    CONSTRAINT uk_audit_entry_event_id UNIQUE (event_id)
);

-- The newest entry. Whoever adds one locks this row first, so two copies of the service can't both add the next one.
CREATE TABLE audit_head (
    id       smallint PRIMARY KEY CHECK (id = 1),
    position bigint   NOT NULL,
    hash     varchar(64) NOT NULL
);
INSERT INTO audit_head (id, position, hash) VALUES (1, 0, repeat('0', 64));

-- The log only grows, whatever the application tries
CREATE FUNCTION refuse_change_of_audit_log() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'the audit log can only be added to';
END
$$;
CREATE TRIGGER audit_entry_only_grows
    BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_entry
    FOR EACH STATEMENT EXECUTE FUNCTION refuse_change_of_audit_log();

-- Messages that are no facts we can read. They are kept for someone to look at, and don't hold up the others.
CREATE TABLE unreadable_message (
    topic            text        NOT NULL,
    partition_number integer     NOT NULL,
    offset_number    bigint      NOT NULL,
    message          text,
    problem          text        NOT NULL,
    received_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (topic, partition_number, offset_number)
);
