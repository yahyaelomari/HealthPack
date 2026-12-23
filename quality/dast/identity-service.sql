-- One patient with a consent that was withdrawn and one that is open, linked to the login pat.jones, and a practitioner
-- linked to dr.doe. So a scan as one of them reaches what is theirs, here and in every service that asks this one.
-- scripts/dast.sh uses this ID for every UUID in the API spec.
INSERT INTO user_link (id, subject, link_type, target_id)
VALUES ('11111111-1111-4111-8111-111111111111', 'aaaaaaaa-0000-4000-8000-000000000001', 'PATIENT',
        '11111111-1111-4111-8111-111111111111'),
       ('22222222-2222-4222-8222-222222222222', 'aaaaaaaa-0000-4000-8000-000000000002', 'PRACTITIONER',
        '11111111-1111-4111-8111-111111111111');

INSERT INTO consent (id, patient_id, scope, granted_at, withdrawn_at, version)
VALUES (gen_random_uuid(), '11111111-1111-4111-8111-111111111111', 'AI_ASSISTANT', now() - interval '3 days', now() - interval '2 days', 1),
       ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', 'AI_ASSISTANT', now() - interval '1 day', NULL, 0);
