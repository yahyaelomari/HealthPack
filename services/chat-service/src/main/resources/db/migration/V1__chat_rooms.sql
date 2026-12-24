-- Where a patient writes with one practitioner, or with the AI assistant. The two people live in other services, so
-- their IDs have no foreign key: they were checked over gRPC when the room was opened.
CREATE TABLE chat_room (
    id                   uuid         PRIMARY KEY,
    type                 varchar(16)  NOT NULL CHECK (type IN ('CARE', 'ASSISTANT')),
    patient_id           uuid         NOT NULL,
    practitioner_id      uuid,
    status               varchar(16)  NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    -- The last message, or the moment it was opened
    last_activity_at     timestamptz  NOT NULL,
    -- Each side has read everything up to here
    patient_read_at      timestamptz  NOT NULL,
    practitioner_read_at timestamptz  NOT NULL,
    -- The question the assistant is working on. After answer_due_at it counts as given up, so a copy of the service
    -- that died with a question doesn't block the room
    question_id          uuid,
    answer_due_at        timestamptz,
    created_at           timestamptz  NOT NULL,
    updated_at           timestamptz  NOT NULL,

    CONSTRAINT chk_chat_room_practitioner CHECK ((type = 'CARE') = (practitioner_id IS NOT NULL)),
    CONSTRAINT chk_chat_room_question CHECK ((question_id IS NULL) = (answer_due_at IS NULL))
);

-- One room for each pair and one with the assistant for each patient, also when it is opened twice at the same moment
CREATE UNIQUE INDEX uq_chat_room_care ON chat_room (patient_id, practitioner_id) WHERE type = 'CARE';
CREATE UNIQUE INDEX uq_chat_room_assistant ON chat_room (patient_id) WHERE type = 'ASSISTANT';

-- "The last message first" for one person
CREATE INDEX idx_chat_room_patient ON chat_room (patient_id, last_activity_at DESC, id DESC);
CREATE INDEX idx_chat_room_practitioner ON chat_room (practitioner_id, last_activity_at DESC, id DESC);

CREATE TABLE chat_message (
    id         uuid         PRIMARY KEY,
    room_id    uuid         NOT NULL REFERENCES chat_room (id),
    sender     varchar(16)  NOT NULL CHECK (sender IN ('PATIENT', 'PRACTITIONER', 'ASSISTANT')),
    body       text         NOT NULL,
    -- Chosen by the sender's app, so a message that is sent again is saved once
    client_id  uuid,
    -- Where an answer of the assistant comes from: [{"documentId", "page", "quote"}]
    citations  jsonb,
    sent_at    timestamptz  NOT NULL,
    created_at timestamptz  NOT NULL,

    CONSTRAINT chk_chat_message_length CHECK (body <> '' AND (sender = 'ASSISTANT' OR char_length(body) <= 4000)),
    CONSTRAINT chk_chat_message_client CHECK ((sender = 'ASSISTANT') = (client_id IS NULL)),
    CONSTRAINT chk_chat_message_citations CHECK ((sender = 'ASSISTANT') = (citations IS NOT NULL)),
    CONSTRAINT uq_chat_message_client UNIQUE (room_id, client_id),
    -- No two messages of a room have the same time, so "everything up to this one" has one meaning.
    -- Its index also serves the history, the newest first
    CONSTRAINT uq_chat_message_time UNIQUE (room_id, sent_at)
);
