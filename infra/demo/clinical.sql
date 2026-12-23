-- A year of visits. Pat Jones's blood pressure and weight come down after the treatment starts, so a chart has a story.
WITH visit (number, patient, practitioner, days_ago, type, reason) AS (
    VALUES (1, 1, 1, 350, 'AMBULATORY', 'Tired and short of breath'),
           (2, 1, 1, 320, 'AMBULATORY', 'Blood pressure follow-up'),
           (3, 1, 1, 230, 'AMBULATORY', 'Blood pressure follow-up'),
           (4, 1, 1, 140, 'VIRTUAL', 'Cold'),
           (5, 1, 1, 50, 'AMBULATORY', 'Blood pressure follow-up'),
           (6, 10, 2, 40, 'AMBULATORY', 'Palpitations'),
           (7, 7, 1, 25, 'EMERGENCY', 'Fall at home'),
           (8, 5, 3, 90, 'AMBULATORY', 'Growth check')
)
INSERT INTO encounter (id, patient_id, practitioner_id, type, status, started_at, ended_at, reason)
SELECT ('eeeeeeee-0000-4000-8000-' || lpad(number::text, 12, '0'))::uuid,
       ('bbbbbbbb-0000-4000-8000-' || lpad(patient::text, 12, '0'))::uuid,
       ('cccccccc-0000-4000-8000-' || lpad(practitioner::text, 12, '0'))::uuid,
       type,
       'FINISHED',
       current_date - days_ago + time '10:00',
       current_date - days_ago + time '10:25',
       reason
FROM visit
ON CONFLICT DO NOTHING;

-- LOINC codes: systolic and diastolic blood pressure, heart rate, weight, temperature
WITH measured (number, visit, code, display, value, unit) AS (
    VALUES (1, 1, '8480-6', 'Systolic blood pressure', 158, 'mmHg'),
           (2, 1, '8462-4', 'Diastolic blood pressure', 98, 'mmHg'),
           (3, 1, '8867-4', 'Heart rate', 88, 'beats/min'),
           (4, 1, '29463-7', 'Body weight', 91.5, 'kg'),
           (5, 2, '8480-6', 'Systolic blood pressure', 149, 'mmHg'),
           (6, 2, '8462-4', 'Diastolic blood pressure', 94, 'mmHg'),
           (7, 2, '29463-7', 'Body weight', 90.2, 'kg'),
           (8, 3, '8480-6', 'Systolic blood pressure', 138, 'mmHg'),
           (9, 3, '8462-4', 'Diastolic blood pressure', 87, 'mmHg'),
           (10, 3, '29463-7', 'Body weight', 87.4, 'kg'),
           (11, 4, '8310-5', 'Body temperature', 37.9, 'Cel'),
           (12, 5, '8480-6', 'Systolic blood pressure', 128, 'mmHg'),
           (13, 5, '8462-4', 'Diastolic blood pressure', 81, 'mmHg'),
           (14, 5, '8867-4', 'Heart rate', 72, 'beats/min'),
           (15, 5, '29463-7', 'Body weight', 84.8, 'kg'),
           (16, 6, '8867-4', 'Heart rate', 104, 'beats/min'),
           (17, 7, '8480-6', 'Systolic blood pressure', 134, 'mmHg'),
           (18, 8, '29463-7', 'Body weight', 27.1, 'kg')
)
INSERT INTO observation (id, encounter_id, code, display, value, unit, recorded_at)
SELECT ('99999999-0000-4000-8000-' || lpad(measured.number::text, 12, '0'))::uuid,
       encounter.id, measured.code, measured.display, measured.value, measured.unit,
       encounter.started_at + interval '5 minutes'
FROM measured
JOIN encounter ON encounter.id = ('eeeeeeee-0000-4000-8000-' || lpad(measured.visit::text, 12, '0'))::uuid
ON CONFLICT DO NOTHING;

-- ICD-10-CM codes
WITH diagnosed (number, visit, code, display, clinical_status) AS (
    VALUES (1, 1, 'I10', 'Essential (primary) hypertension', 'ACTIVE'),
           (2, 4, 'J06.9', 'Acute upper respiratory infection, unspecified', 'RESOLVED'),
           (3, 6, 'R00.2', 'Palpitations', 'ACTIVE'),
           (4, 7, 'M54.50', 'Low back pain, unspecified', 'ACTIVE')
)
INSERT INTO clinical_condition (id, encounter_id, code, display, clinical_status, onset_date, recorded_at)
SELECT ('88888888-0000-4000-8000-' || lpad(diagnosed.number::text, 12, '0'))::uuid,
       encounter.id, diagnosed.code, diagnosed.display, diagnosed.clinical_status,
       encounter.started_at::date, encounter.started_at + interval '10 minutes'
FROM diagnosed
JOIN encounter ON encounter.id = ('eeeeeeee-0000-4000-8000-' || lpad(diagnosed.visit::text, 12, '0'))::uuid
ON CONFLICT DO NOTHING;
