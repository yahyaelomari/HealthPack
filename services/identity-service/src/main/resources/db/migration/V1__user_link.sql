-- Connects a Keycloak login (the token's "sub" claim) to the record it stands for in another service.
-- target_id points at patient-service or scheduling-service, so it has no foreign key.
CREATE TABLE user_link (
    id          uuid PRIMARY KEY,
    subject     varchar(64)  NOT NULL,
    link_type   varchar(16)  NOT NULL,
    target_id   uuid         NOT NULL,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),

    -- One login is at most one patient and one practitioner, and nobody shares a record.
    -- The first index also serves the lookup by subject, which runs on every patient request.
    CONSTRAINT uk_user_link_subject UNIQUE (subject, link_type),
    CONSTRAINT uk_user_link_target UNIQUE (link_type, target_id)
);
