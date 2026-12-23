-- Facts that wait to be published to Kafka. Each is written in the same transaction as the change it is about,
-- and deleted once Kafka has confirmed it. See docs/adr/0012-facts-in-kafka.md
CREATE TABLE outbox_event (
    position   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    topic      varchar(100) NOT NULL,
    subject    uuid         NOT NULL,
    event      jsonb        NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now()
);
