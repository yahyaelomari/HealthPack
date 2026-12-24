-- What each patient takes at the moment
INSERT INTO prescription (id, encounter_id, patient_id, practitioner_id, code, display, dosage, quantity, days_supply, refills, times_dispensed, status, issued_at, version, created_at, updated_at)
SELECT md5(patient || code)::uuid,
       ('eeeeeeee-2000-4000-8000-' || lpad((patient * 10 + 1)::text, 12, '0'))::uuid,
       ('bbbbbbbb-2000-4000-8000-' || lpad(patient::text, 12, '0'))::uuid,
       ('cccccccc-2000-4000-8000-' || lpad((101 + patient % 20)::text, 12, '0'))::uuid,
       code, display, dosage, 30, 30, 2, 0, 'ACTIVE', now() - interval '60 days', 0, now(), now()
FROM generate_series(10001, 15000) AS patient,
     (VALUES ('314076', 'lisinopril 10 MG Oral Tablet', '1 tablet each morning'),
             ('197361', 'amlodipine 5 MG Oral Tablet', '1 tablet each evening')) AS drug (code, display, dosage)
ON CONFLICT DO NOTHING;
