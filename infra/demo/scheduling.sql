-- Dr. Jamie Doe is the practitioner behind the login dr.doe.
INSERT INTO practitioner (id, npi, full_name, specialty)
VALUES ('cccccccc-0000-4000-8000-000000000001', '9000000001', 'Dr. Jamie Doe', 'GENERAL_PRACTICE'),
       ('cccccccc-0000-4000-8000-000000000002', '9000000002', 'Dr. Nora Winther', 'CARDIOLOGY'),
       ('cccccccc-0000-4000-8000-000000000003', '9000000003', 'Dr. Idris Mansour', 'PEDIATRICS'),
       ('cccccccc-0000-4000-8000-000000000004', '9000000004', 'Dr. Clara Voss', 'DERMATOLOGY'),
       ('cccccccc-0000-4000-8000-000000000005', '9000000005', 'Dr. Tomas Reyes', 'PSYCHIATRY')
ON CONFLICT DO NOTHING;

-- Mailpit catches everything that is sent to them
UPDATE practitioner
SET email = lower(replace(substr(full_name, 5), ' ', '.')) || '@clinic.example'
WHERE npi LIKE '900000000_' AND email IS NULL;

-- Everyone works Monday to Friday, 9:00 to 12:00 and 14:00 to 17:00
INSERT INTO availability_rule (id, practitioner_id, day_of_week, start_time, end_time, slot_minutes)
SELECT gen_random_uuid(), practitioner.id, day, hours.opens, hours.closes, 30
FROM practitioner,
     unnest(ARRAY['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY']) AS day,
     (VALUES (time '09:00', time '12:00'), (time '14:00', time '17:00')) AS hours (opens, closes)
WHERE practitioner.npi LIKE '900000000_'
ON CONFLICT DO NOTHING;

-- Dates count from the day this runs: 0 is today, 1 the next working day. A second run changes nothing.
WITH calendar AS (
    SELECT 0 AS ahead, current_date AS day
    UNION ALL
    SELECT row_number() OVER (ORDER BY day), day::date
    FROM generate_series(current_date + 1, current_date + 21, interval '1 day') AS day
    WHERE extract(isodow FROM day) < 6
),
plan (number, practitioner, patient, ahead, starts, status, reason) AS (
    VALUES (1, 1, 2, 0, time '09:00', 'COMPLETED', 'Sore throat'),
           (2, 1, 3, 0, time '09:30', 'COMPLETED', 'Follow-up'),
           (3, 1, 4, 0, time '10:30', 'CONFIRMED', 'Yearly check-up'),
           (4, 1, 7, 0, time '14:00', 'CONFIRMED', 'Back pain'),
           (5, 1, 8, 0, time '14:30', 'CANCELLED', 'Travel vaccination'),
           (6, 1, 9, 0, time '15:30', 'REQUESTED', 'Headaches'),
           (7, 1, 1, 2, time '10:00', 'CONFIRMED', 'Blood pressure check'),
           (8, 2, 1, 6, time '14:30', 'REQUESTED', 'First cardiology visit'),
           (9, 2, 10, 1, time '09:00', 'CONFIRMED', 'Palpitations'),
           (10, 3, 5, 1, time '09:30', 'CONFIRMED', 'Growth check'),
           (11, 3, 6, 1, time '10:00', 'REQUESTED', 'Vaccination'),
           (12, 4, 8, 3, time '16:00', 'CONFIRMED', 'Skin check')
)
INSERT INTO appointment (id, practitioner_id, patient_id, slot_start, slot_end, status, reason, cancel_reason)
SELECT ('dddddddd-0000-4000-8000-' || lpad(plan.number::text, 12, '0'))::uuid,
       ('cccccccc-0000-4000-8000-' || lpad(plan.practitioner::text, 12, '0'))::uuid,
       ('bbbbbbbb-0000-4000-8000-' || lpad(plan.patient::text, 12, '0'))::uuid,
       (calendar.day + plan.starts) AT TIME ZONE 'UTC',
       (calendar.day + plan.starts) AT TIME ZONE 'UTC' + interval '30 minutes',
       plan.status,
       plan.reason,
       CASE plan.status WHEN 'CANCELLED' THEN 'The trip is off' END
FROM plan
JOIN calendar USING (ahead)
ON CONFLICT DO NOTHING;
