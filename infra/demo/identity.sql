-- Which record each demo login stands for. The subjects are the user IDs in infra/keycloak/healthpack-realm.json.
INSERT INTO user_link (id, subject, link_type, target_id)
VALUES ('ffffffff-0000-4000-8000-000000000001', 'aaaaaaaa-0000-4000-8000-000000000001', 'PATIENT', 'bbbbbbbb-0000-4000-8000-000000000001'),
       ('ffffffff-0000-4000-8000-000000000002', 'aaaaaaaa-0000-4000-8000-000000000002', 'PRACTITIONER', 'cccccccc-0000-4000-8000-000000000001')
ON CONFLICT DO NOTHING;
