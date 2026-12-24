-- Finds texts by any part of them, with an index. It comes with PostgreSQL.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- What a code means. A withdrawn code stays with active = false, because old records use it.
CREATE TABLE concept (
    system   varchar(16)  NOT NULL,
    code     varchar(32)  NOT NULL,
    category varchar(16)  NOT NULL,
    display  text         NOT NULL,
    unit     varchar(32),
    active   boolean      NOT NULL DEFAULT true,
    PRIMARY KEY (system, code),
    CONSTRAINT chk_concept_category CHECK (
        (system = 'ICD10CM' AND category = 'DIAGNOSIS')
        OR (system = 'LOINC' AND category IN ('MEASUREMENT', 'PANEL'))
        OR (system = 'RXNORM' AND category IN ('DRUG', 'INGREDIENT')))
);

-- A search for a part of the text, and one for the beginning of a code
CREATE INDEX idx_concept_display ON concept USING gin (lower(display) gin_trgm_ops);
CREATE INDEX idx_concept_code ON concept (category, code text_pattern_ops);

-- What a drug consists of. Both are RxNorm codes.
CREATE TABLE drug_ingredient (
    drug       varchar(32) NOT NULL,
    ingredient varchar(32) NOT NULL,
    PRIMARY KEY (drug, ingredient)
);
