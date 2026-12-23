-- What was prescribed in the visits in clinical.sql. For Pat Jones there is one of each kind: something to fetch, one
-- with refills left, a finished one and a cancelled one. Prescribe sildenafil to Elena Petrova to see a drug refused.
-- RxNorm codes. "fetched" is how many days ago it was handed out for the last time
WITH prescribed (number, visit, patient, practitioner, days_ago, code, display, dosage, quantity, days, refills, dispensed, fetched, status, cancel_reason) AS (
    VALUES (1, 1, 1, 1, 350, '314076', 'lisinopril 10 MG Oral Tablet', '1 tablet each morning', 90, 90, 6, 4, 45, 'ACTIVE', NULL),
           (2, 5, 1, 1, 2, '197361', 'amlodipine 5 MG Oral Tablet', '1 tablet each evening', 30, 30, 2, 0, NULL, 'ACTIVE', NULL),
           (3, 4, 1, 1, 140, '308191', 'amoxicillin 500 MG Oral Capsule', '1 capsule three times a day', 21, 7, 0, 1, 140, 'COMPLETED', NULL),
           (4, 3, 1, 1, 230, '197805', 'ibuprofen 400 MG Oral Tablet', '1 tablet when it hurts, at most 3 a day', 30, 10, 1, 1, 230, 'CANCELLED', 'It is hard on the kidneys together with lisinopril'),
           (5, 6, 10, 2, 40, '198039', 'nitroglycerin 0.4 MG Sublingual Tablet', '1 tablet under the tongue when the chest hurts', 25, 90, 3, 1, 39, 'ACTIVE', NULL)
)
INSERT INTO prescription (id, encounter_id, patient_id, practitioner_id, code, display, dosage, quantity, days_supply, refills, times_dispensed, supply_until, status, issued_at, cancel_reason, version, created_at, updated_at)
SELECT ('14141414-0000-4000-8000-' || lpad(number::text, 12, '0'))::uuid,
       ('eeeeeeee-0000-4000-8000-' || lpad(visit::text, 12, '0'))::uuid,
       ('bbbbbbbb-0000-4000-8000-' || lpad(patient::text, 12, '0'))::uuid,
       ('cccccccc-0000-4000-8000-' || lpad(practitioner::text, 12, '0'))::uuid,
       code, display, dosage, quantity, days, refills, dispensed,
       current_date - fetched + days + time '16:00',
       status, current_date - days_ago + time '10:20', cancel_reason, dispensed, now(), now()
FROM prescribed
ON CONFLICT DO NOTHING;

-- One row for each time, the last one on the day above and the others 90 days apart
INSERT INTO dispense (id, prescription_id, number, quantity, idempotency_key, dispensed_at, created_at)
SELECT md5(prescription.id::text || time_number)::uuid, prescription.id, time_number, prescription.quantity,
       md5('key' || prescription.id::text || time_number)::uuid,
       prescription.supply_until - make_interval(days => prescription.days_supply * (prescription.times_dispensed - time_number + 1)),
       now()
FROM prescription
CROSS JOIN LATERAL generate_series(1, prescription.times_dispensed) AS time_number
WHERE prescription.id::text LIKE '14141414-0000-4000-8000-%'
ON CONFLICT DO NOTHING;
