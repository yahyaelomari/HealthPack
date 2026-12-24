-- One room with a message for ZAP to attack, between the patient of pat.jones and the practitioner of dr.doe, as
-- identity-service.sql links them. scripts/dast.sh uses this ID for every UUID in the API spec.
INSERT INTO chat_room (id, type, patient_id, practitioner_id, status, last_activity_at, patient_read_at, practitioner_read_at,
                       created_at, updated_at)
VALUES ('11111111-1111-4111-8111-111111111111', 'CARE', '11111111-1111-4111-8111-111111111111',
        '11111111-1111-4111-8111-111111111111', 'OPEN', now() - interval '1 hour', now() - interval '1 day',
        now() - interval '1 day', now() - interval '1 day', now() - interval '1 hour');

INSERT INTO chat_message (id, room_id, sender, body, client_id, sent_at, created_at)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', 'PATIENT', 'dast',
        '22222222-2222-4222-8222-222222222222', now() - interval '1 hour', now() - interval '1 hour');
