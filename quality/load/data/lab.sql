-- The two blood tests of each patient that clinical.sql has the reports of
INSERT INTO lab_order (id, encounter_id, patient_id, practitioner_id, code, display, priority, status, ordered_at, version, created_at, updated_at)
SELECT ('12121212-2000-4000-8000-' || lpad((patient * 10 + visit)::text, 12, '0'))::uuid,
       ('eeeeeeee-2000-4000-8000-' || lpad((patient * 10 + visit)::text, 12, '0'))::uuid,
       ('bbbbbbbb-2000-4000-8000-' || lpad(patient::text, 12, '0'))::uuid,
       ('cccccccc-2000-4000-8000-' || lpad((101 + patient % 20)::text, 12, '0'))::uuid,
       '24321-2', 'Basic metabolic 2000 panel - Serum or Plasma', 'ROUTINE', 'RESULTED',
       now() - make_interval(days => visit * 60, mins => patient % 600), 0, now(), now()
FROM generate_series(10001, 15000) AS patient, generate_series(1, 2) AS visit
ON CONFLICT DO NOTHING;

INSERT INTO lab_result (id, lab_order_id, patient_id, code, display, value, unit, reference_low, reference_high, flag, measured_at, created_at)
SELECT md5(lab_order.id || measured.code)::uuid, lab_order.id, patient_id, measured.code, measured.display, measured.value,
       measured.unit, measured.low, measured.high, 'NORMAL', ordered_at + interval '4 hours', now()
FROM lab_order,
     (VALUES ('2823-3', 'Potassium [Moles/volume] in Serum or Plasma', 4.1, 'mmol/L', 3.5, 5.1),
             ('2951-2', 'Sodium [Moles/volume] in Serum or Plasma', 140, 'mmol/L', 136, 145),
             ('2160-0', 'Creatinine [Mass/volume] in Serum or Plasma', 0.9, 'mg/dL', 0.7, 1.3)) AS measured (code, display, value, unit, low, high)
WHERE lab_order.id::text LIKE '12121212-2000-%'
ON CONFLICT DO NOTHING;
