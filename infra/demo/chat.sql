-- Two conversations: Pat Jones with Dr. Doe, who has one message to read, and Elena Petrova with another practitioner.
-- What the assistant says is left out: it only answers from real documents.
INSERT INTO chat_room (id, type, patient_id, practitioner_id, status, last_activity_at, patient_read_at, practitioner_read_at, created_at, updated_at)
VALUES ('16161616-0000-4000-8000-000000000001', 'CARE', 'bbbbbbbb-0000-4000-8000-000000000001', 'cccccccc-0000-4000-8000-000000000001',
        'OPEN', current_date - 1 + time '18:42', current_date - 1 + time '18:42', current_date - 1 + time '12:30', current_date - 2 + time '17:05', now()),
       ('16161616-0000-4000-8000-000000000002', 'CARE', 'bbbbbbbb-0000-4000-8000-000000000010', 'cccccccc-0000-4000-8000-000000000002',
        'CLOSED', current_date - 38 + time '09:20', current_date - 38 + time '09:20', current_date - 38 + time '09:20', current_date - 39 + time '16:00', now())
ON CONFLICT DO NOTHING;

WITH written (number, room, sender, days_ago, at, body) AS (
    VALUES (1, 1, 'PATIENT', 2, time '17:05', 'Hello, I started the new tablets yesterday evening. Can I take them with food?'),
           (2, 1, 'PRACTITIONER', 1, time '12:28', E'Hello Pat. Yes, with or without food, as you like.\n\nJust take them at the same time every evening.'),
           (3, 1, 'PATIENT', 1, time '18:42', 'Thank you! And do I go on with the ones in the morning?'),
           (4, 2, 'PATIENT', 39, time '16:00', 'How do I keep the small tablets for my chest?'),
           (5, 2, 'PRACTITIONER', 38, time '09:20', 'In the brown bottle they came in, closed and away from heat.')
)
INSERT INTO chat_message (id, room_id, sender, body, client_id, sent_at, created_at)
SELECT ('17171717-0000-4000-8000-' || lpad(number::text, 12, '0'))::uuid,
       ('16161616-0000-4000-8000-' || lpad(room::text, 12, '0'))::uuid,
       sender, body, md5('client' || number)::uuid, current_date - days_ago + at, current_date - days_ago + at
FROM written
WHERE EXISTS (SELECT 1 FROM chat_room WHERE id = ('16161616-0000-4000-8000-' || lpad(room::text, 12, '0'))::uuid)
ON CONFLICT DO NOTHING;
