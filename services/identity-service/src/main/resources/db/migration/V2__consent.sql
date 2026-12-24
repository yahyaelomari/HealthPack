-- What a patient allows, from when until when. A row never disappears: taking a consent back sets withdrawn_at, and
-- allowing it again makes a new row. So the table always shows what was allowed on a given day.
-- The patient lives in patient-service, so the ID has no foreign key.
CREATE TABLE consent (
    id           uuid        PRIMARY KEY,
    patient_id   uuid        NOT NULL,
    scope        varchar(32) NOT NULL CHECK (scope IN ('AI_ASSISTANT')),
    granted_at   timestamptz NOT NULL,
    -- Empty while the patient still allows it
    withdrawn_at timestamptz,
    version      bigint      NOT NULL,

    CONSTRAINT chk_consent_period CHECK (withdrawn_at >= granted_at)
);

-- Allowed is allowed: two clicks at the same moment can't make two open rows.
-- It also answers "may I?", which other services ask all the time.
CREATE UNIQUE INDEX uq_consent_open ON consent (patient_id, scope) WHERE withdrawn_at IS NULL;

-- The history of one patient, newest first
CREATE INDEX idx_consent_patient ON consent (patient_id, granted_at DESC, id DESC);
