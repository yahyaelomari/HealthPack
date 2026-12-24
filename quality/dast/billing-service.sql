-- For pat.jones: an invoice to pay, with a payment that ran out, and one that an insurer is asked about. And a draft.
-- scripts/dast.sh uses the ID 1111... for every UUID in the API spec, so that is the invoice and the claim it reaches.
INSERT INTO invoice (id, encounter_id, patient_id, status, currency, number, issued_on, due_on, version, created_at, updated_at)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111',
        '11111111-1111-4111-8111-111111111111', 'ISSUED', 'EUR', '2026-000001', '2026-01-05', '2026-02-04', 0, now(), now()),
       ('22222222-2222-4222-8222-222222222222', '22222222-2222-4222-8222-222222222222',
        '11111111-1111-4111-8111-111111111111', 'DRAFT', 'EUR', NULL, NULL, NULL, 0, now(), now()),
       ('33333333-3333-4333-8333-333333333333', '33333333-3333-4333-8333-333333333333',
        '11111111-1111-4111-8111-111111111111', 'ISSUED', 'EUR', '2026-000002', '2026-01-06', '2026-02-05', 0, now(), now());
INSERT INTO invoice_counter (year, last_number) VALUES (2026, 2);

INSERT INTO invoice_line (id, invoice_id, code, description, unit_amount, quantity, created_at)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', 'VISIT-AMB',
        'Visit at the clinic', 6500, 1, now()),
       (gen_random_uuid(), '22222222-2222-4222-8222-222222222222', 'VISIT-AMB', 'Visit at the clinic', 6500, 1, now()),
       (gen_random_uuid(), '33333333-3333-4333-8333-333333333333', 'VISIT-AMB', 'Visit at the clinic', 6500, 1, now());

INSERT INTO payment (id, invoice_id, status, amount, currency, session_id, page_url, started_at, tries, version)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', 'EXPIRED', 6500, 'EUR',
        'cs_test_invented', 'https://checkout.example/cs_test_invented', now() - interval '1 day', 0, 0);

INSERT INTO claim (id, invoice_id, status, insurer, member_number, submitted_at, version)
VALUES ('11111111-1111-4111-8111-111111111111', '33333333-3333-4333-8333-333333333333', 'OPEN', 'Invented Insurance',
        'M-0001', now(), 0);
