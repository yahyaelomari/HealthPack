-- One draft with one line. scripts/dast.sh uses this ID for every UUID in the API spec.
INSERT INTO invoice (id, encounter_id, patient_id, status, currency, version, created_at, updated_at)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111',
        '11111111-1111-4111-8111-111111111111', 'DRAFT', 'EUR', 0, now(), now());
INSERT INTO invoice_line (id, invoice_id, code, description, unit_amount, quantity, created_at)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', 'VISIT-AMB',
        'Visit at the clinic', 6500, 1, now());
