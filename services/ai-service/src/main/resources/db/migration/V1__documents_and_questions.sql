-- Vectors and the distance between them. In production only a superuser may add this, and has done it already:
-- infra/production/databases.sh
CREATE EXTENSION IF NOT EXISTS vector;

-- What the assistant can read: the documents of the patients who allow it, in pieces, and without names and other
-- identifiers. Documents and patients live in other services, so their IDs have no foreign key.
CREATE TABLE document_piece (
    document_id uuid         NOT NULL,
    -- The order inside the document, from 0
    position    integer      NOT NULL CHECK (position >= 0),
    patient_id  uuid         NOT NULL,
    page        integer      NOT NULL CHECK (page >= 1),
    text        text         NOT NULL,
    -- Of voyage-3.5. Vectors of two models can't be compared, so another model means reading all documents again
    embedding   vector(1024) NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),

    PRIMARY KEY (document_id, position)
);

-- Every search looks at the pieces of one patient and compares them all. There is no HNSW index on purpose, see ADR 17
CREATE INDEX idx_document_piece_patient ON document_piece (patient_id);

-- What a patient asked and what the answer was, both without identifiers. The row is there before the consent is
-- checked, without any text. A withdrawal deletes it, and an answer that is still being written then finds no row.
CREATE TABLE rag_query (
    -- From chat-service, and the same for every try of one question
    id                uuid         PRIMARY KEY,
    patient_id        uuid         NOT NULL,
    question          text,
    answer            text,
    -- The document, the page and the quote for each statement
    citations         jsonb,
    -- Null when the documents held nothing about it, because then no model is asked
    model             varchar(100),
    input_tokens      integer,
    cache_read_tokens integer,
    output_tokens     integer,
    asked_at          timestamptz  NOT NULL,
    answered_at       timestamptz,

    CONSTRAINT chk_rag_query_all_or_nothing CHECK (num_nonnulls(question, answer, citations, answered_at) IN (0, 4))
);

-- "Newest first" for one patient
CREATE INDEX idx_rag_query_patient ON rag_query (patient_id, asked_at DESC, id DESC);
-- For the job that deletes old ones
CREATE INDEX idx_rag_query_asked_at ON rag_query (asked_at);

-- Which questions count for today's limit. IDs only, so it stays when the patient takes back the consent. Otherwise
-- doing that would also start the limit again.
CREATE TABLE asked_question (
    id         uuid PRIMARY KEY,
    patient_id uuid NOT NULL,
    asked_on   date NOT NULL
);

CREATE INDEX idx_asked_question_patient ON asked_question (patient_id, asked_on);

-- Which copy of this service runs a scheduled job at the moment
CREATE TABLE shedlock (
    name       varchar(64)  PRIMARY KEY,
    lock_until timestamp    NOT NULL,
    locked_at  timestamp    NOT NULL,
    locked_by  varchar(255) NOT NULL
);
