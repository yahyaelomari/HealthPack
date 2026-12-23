-- One order that waits for its result. scripts/dast.sh uses this ID for every UUID in the API spec.
INSERT INTO lab_order (id, encounter_id, patient_id, practitioner_id, code, display, priority, status, ordered_at, version, created_at, updated_at)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111',
        '11111111-1111-4111-8111-111111111111', '58410-2', 'CBC panel - Blood by Automated count', 'ROUTINE', 'ORDERED', now(), 0, now(), now());
