-- Five visits of each patient, each with three measurements and a diagnosis, and a lab report for two of them
INSERT INTO encounter (id, patient_id, practitioner_id, type, status, started_at, ended_at, reason)
SELECT ('eeeeeeee-2000-4000-8000-' || lpad((patient * 10 + visit)::text, 12, '0'))::uuid,
       ('bbbbbbbb-2000-4000-8000-' || lpad(patient::text, 12, '0'))::uuid,
       ('cccccccc-2000-4000-8000-' || lpad((101 + patient % 20)::text, 12, '0'))::uuid,
       'AMBULATORY',
       'FINISHED',
       now() - make_interval(days => visit * 60, mins => patient % 600),
       now() - make_interval(days => visit * 60, mins => patient % 600 - 20),
       'Invented for a load test'
FROM generate_series(10001, 15000) AS patient, generate_series(1, 5) AS visit
ON CONFLICT DO NOTHING;

INSERT INTO observation (id, encounter_id, code, display, value, unit, recorded_at)
SELECT md5(encounter.id || code)::uuid, encounter.id, code, display, value, unit, started_at + interval '5 minutes'
FROM encounter,
     (VALUES ('8480-6', 'Systolic blood pressure', 128, 'mmHg'),
             ('8462-4', 'Diastolic blood pressure', 81, 'mmHg'),
             ('8867-4', 'Heart rate', 72, 'beats/min')) AS measured (code, display, value, unit)
WHERE encounter.id::text LIKE 'eeeeeeee-2000-%'
ON CONFLICT DO NOTHING;

INSERT INTO clinical_condition (id, encounter_id, code, display, clinical_status, recorded_at)
SELECT md5(id || 'I10')::uuid, id, 'I10', 'Essential (primary) hypertension', 'ACTIVE', started_at + interval '10 minutes'
FROM encounter
WHERE id::text LIKE 'eeeeeeee-2000-%'
ON CONFLICT DO NOTHING;

INSERT INTO lab_report (lab_order_id, encounter_id, code, display, outcome, reported_at)
SELECT replace(id::text, 'eeeeeeee', '12121212')::uuid, id, '24321-2', 'Basic metabolic 2000 panel - Serum or Plasma', 'NORMAL',
       started_at + interval '4 hours'
FROM encounter
WHERE id::text LIKE 'eeeeeeee-2000-%' AND right(id::text, 1) IN ('1', '2')
ON CONFLICT DO NOTHING;
