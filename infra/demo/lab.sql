-- Blood tests that belong to the visits in clinical.sql. Pat Jones's potassium rises after the treatment starts, up to
-- a dangerous value two days ago, so the page of one value has a story. One order still waits for the laboratory.
-- LOINC codes: basic metabolic panel, complete blood count
WITH ordered (number, visit, patient, practitioner, days_ago, code, display, priority, status) AS (
    VALUES (1, 1, 1, 1, 350, '24321-2', 'Basic metabolic 2000 panel - Serum or Plasma', 'ROUTINE', 'RESULTED'),
           (2, 2, 1, 1, 320, '24321-2', 'Basic metabolic 2000 panel - Serum or Plasma', 'ROUTINE', 'RESULTED'),
           (3, 3, 1, 1, 230, '24321-2', 'Basic metabolic 2000 panel - Serum or Plasma', 'ROUTINE', 'RESULTED'),
           (4, 5, 1, 1, 50, '24321-2', 'Basic metabolic 2000 panel - Serum or Plasma', 'ROUTINE', 'RESULTED'),
           (5, 5, 1, 1, 2, '24321-2', 'Basic metabolic 2000 panel - Serum or Plasma', 'URGENT', 'RESULTED'),
           (6, 5, 1, 1, 0, '58410-2', 'CBC panel - Blood by Automated count', 'ROUTINE', 'ORDERED'),
           (7, 6, 10, 2, 40, '58410-2', 'CBC panel - Blood by Automated count', 'ROUTINE', 'RESULTED')
)
INSERT INTO lab_order (id, encounter_id, patient_id, practitioner_id, code, display, priority, status, ordered_at, version, created_at, updated_at)
SELECT ('12121212-0000-4000-8000-' || lpad(number::text, 12, '0'))::uuid,
       ('eeeeeeee-0000-4000-8000-' || lpad(visit::text, 12, '0'))::uuid,
       ('bbbbbbbb-0000-4000-8000-' || lpad(patient::text, 12, '0'))::uuid,
       ('cccccccc-0000-4000-8000-' || lpad(practitioner::text, 12, '0'))::uuid,
       code, display, priority, status,
       current_date - days_ago + time '10:15', 0, now(), now()
FROM ordered
ON CONFLICT DO NOTHING;

WITH measured (number, lab_order, code, display, value, unit, low, high, flag) AS (
    VALUES (1, 1, '2823-3', 'Potassium [Moles/volume] in Serum or Plasma', 4.1, 'mmol/L', 3.5, 5.1, 'NORMAL'),
           (2, 1, '2160-0', 'Creatinine [Mass/volume] in Serum or Plasma', 0.9, 'mg/dL', 0.7, 1.3, 'NORMAL'),
           (3, 2, '2823-3', 'Potassium [Moles/volume] in Serum or Plasma', 4.4, 'mmol/L', 3.5, 5.1, 'NORMAL'),
           (4, 2, '2160-0', 'Creatinine [Mass/volume] in Serum or Plasma', 1.0, 'mg/dL', 0.7, 1.3, 'NORMAL'),
           (5, 3, '2823-3', 'Potassium [Moles/volume] in Serum or Plasma', 4.7, 'mmol/L', 3.5, 5.1, 'NORMAL'),
           (6, 3, '2160-0', 'Creatinine [Mass/volume] in Serum or Plasma', 1.1, 'mg/dL', 0.7, 1.3, 'NORMAL'),
           (7, 4, '2823-3', 'Potassium [Moles/volume] in Serum or Plasma', 5.4, 'mmol/L', 3.5, 5.1, 'HIGH'),
           (8, 4, '2160-0', 'Creatinine [Mass/volume] in Serum or Plasma', 1.4, 'mg/dL', 0.7, 1.3, 'HIGH'),
           (9, 5, '2823-3', 'Potassium [Moles/volume] in Serum or Plasma', 6.6, 'mmol/L', 3.5, 5.1, 'CRITICAL_HIGH'),
           (10, 5, '2160-0', 'Creatinine [Mass/volume] in Serum or Plasma', 1.6, 'mg/dL', 0.7, 1.3, 'HIGH'),
           (11, 7, '718-7', 'Hemoglobin [Mass/volume] in Blood', 11.2, 'g/dL', 12.0, 15.5, 'LOW')
)
INSERT INTO lab_result (id, lab_order_id, patient_id, code, display, value, unit, reference_low, reference_high, flag, measured_at, created_at)
SELECT ('13131313-0000-4000-8000-' || lpad(measured.number::text, 12, '0'))::uuid,
       lab_order.id, lab_order.patient_id, measured.code, measured.display, measured.value, measured.unit,
       measured.low, measured.high, measured.flag, lab_order.ordered_at + interval '4 hours', now()
FROM measured
JOIN lab_order ON lab_order.id = ('12121212-0000-4000-8000-' || lpad(measured.lab_order::text, 12, '0'))::uuid
ON CONFLICT DO NOTHING;
