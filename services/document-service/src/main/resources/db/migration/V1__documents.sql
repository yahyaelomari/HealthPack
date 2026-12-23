-- One row per document somebody asked for, from the moment it is asked for until it is made or given up.
CREATE TABLE document_job (
    id              uuid PRIMARY KEY,
    -- RabbitMQ can deliver a command twice. Both copies have the same key and end up at the same row.
    idempotency_key varchar(200) NOT NULL,
    type            varchar(50)  NOT NULL,
    -- A patient in patient-service's own database, so no foreign key
    patient_id      uuid         NOT NULL,
    content         jsonb        NOT NULL,
    status          varchar(16)  NOT NULL,
    attempts        integer      NOT NULL DEFAULT 0,
    correlation_id  varchar(64),
    version         bigint       NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT uk_document_job_idempotency_key UNIQUE (idempotency_key)
);

-- The administrator's list, newest first, with and without a status
CREATE INDEX idx_document_job_status ON document_job (status, created_at, id);
CREATE INDEX idx_document_job_created ON document_job (created_at, id);

-- A finished document. The file itself is in object storage under object_key.
CREATE TABLE stored_document (
    id         uuid PRIMARY KEY,
    -- One document per job, even when two copies of the service work on it at the same moment
    job_id     uuid         NOT NULL,
    type       varchar(50)  NOT NULL,
    patient_id uuid         NOT NULL,
    object_key varchar(200) NOT NULL,
    sha256     char(64)     NOT NULL,
    size_bytes bigint       NOT NULL,
    page_count integer      NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT uk_stored_document_job UNIQUE (job_id),
    CONSTRAINT fk_stored_document_job FOREIGN KEY (job_id) REFERENCES document_job (id),
    CONSTRAINT chk_stored_document_not_empty CHECK (size_bytes > 0 AND page_count > 0)
);

-- A patient's documents, newest first
CREATE INDEX idx_stored_document_patient ON stored_document (patient_id, created_at, id);
