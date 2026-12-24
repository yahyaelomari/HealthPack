-- One prescription that was handed out once and has refills left. scripts/dast.sh uses this ID for every UUID in the API spec.
INSERT INTO prescription (id, encounter_id, patient_id, practitioner_id, code, display, dosage, quantity, days_supply, refills, times_dispensed, supply_until, status, issued_at, version, created_at, updated_at)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111',
        '11111111-1111-4111-8111-111111111111', '855332', 'warfarin sodium 5 MG Oral Tablet', '1 tablet each evening', 30, 30, 12, 1, now() + interval '30 days', 'ACTIVE', now(), 0, now(), now());
INSERT INTO dispense (id, prescription_id, number, quantity, idempotency_key, dispensed_at, created_at)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', 1, 30, '22222222-2222-4222-8222-222222222222', now(), now());
