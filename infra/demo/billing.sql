-- Invoices for the visits in clinical.sql: two drafts to check, and for Pat Jones one to pay, two that are late and one
-- that is void. The numbers come from the same counter as real ones, so the next real invoice counts on from them.
WITH visit (number, patient, days_ago, status, void_reason) AS (
    VALUES (1, 1, 350, 'VOID', 'Charged twice'),
           (2, 1, 320, 'ISSUED', NULL),
           (3, 1, 230, 'ISSUED', NULL),
           (4, 1, 140, 'ISSUED', NULL),
           (5, 1, 50, 'DRAFT', NULL),
           (6, 10, 40, 'DRAFT', NULL),
           (7, 7, 25, 'ISSUED', NULL)
), dated AS (
    SELECT *,
           ('eeeeeeee-0000-4000-8000-' || lpad(number::text, 12, '0'))::uuid AS encounter_id,
           -- The one of visit 4 was forgotten for a while, and is still in time
           CASE number WHEN 4 THEN current_date - 5 ELSE current_date - days_ago + 2 END AS issued_on
    FROM visit
), fresh AS (
    SELECT * FROM dated
    WHERE NOT EXISTS (SELECT 1 FROM invoice WHERE invoice.encounter_id = dated.encounter_id)
), counted AS (
    SELECT fresh.*,
           extract(year FROM issued_on)::int AS year,
           row_number() OVER (PARTITION BY extract(year FROM issued_on), status = 'DRAFT' ORDER BY issued_on) AS place
    FROM fresh
), counter AS (
    INSERT INTO invoice_counter (year, last_number)
    SELECT year, count(*) FROM counted WHERE status <> 'DRAFT' GROUP BY year
    ON CONFLICT (year) DO UPDATE SET last_number = invoice_counter.last_number + excluded.last_number
    RETURNING year, last_number
)
INSERT INTO invoice (id, encounter_id, patient_id, status, currency, number, issued_on, due_on, void_reason, version, created_at, updated_at)
SELECT ('15151515-0000-4000-8000-' || lpad(counted.number::text, 12, '0'))::uuid,
       encounter_id,
       ('bbbbbbbb-0000-4000-8000-' || lpad(patient::text, 12, '0'))::uuid,
       status, 'EUR',
       CASE WHEN status <> 'DRAFT' THEN counted.year || '-' || lpad((counter.last_number
           - count(*) FILTER (WHERE status <> 'DRAFT') OVER (PARTITION BY counted.year) + place)::text, 6, '0') END,
       CASE WHEN status <> 'DRAFT' THEN issued_on END,
       CASE WHEN status <> 'DRAFT' THEN issued_on + 30 END,
       void_reason, 0, current_date - days_ago + time '10:30', now()
FROM counted
LEFT JOIN counter ON counter.year = counted.year;

WITH line (number, visit, code, quantity) AS (
    VALUES (1, 1, 'VISIT-AMB', 1), (2, 1, 'LAB-BASIC', 1),
           (3, 2, 'VISIT-AMB', 1), (4, 2, 'LAB-DRAW', 1), (5, 2, 'LAB-BASIC', 1),
           (6, 3, 'VISIT-AMB', 1), (7, 3, 'LAB-BASIC', 1),
           (8, 4, 'VISIT-VIR', 1),
           (9, 5, 'VISIT-AMB', 1), (10, 5, 'LAB-DRAW', 2), (11, 5, 'LAB-BASIC', 2),
           (12, 6, 'VISIT-AMB', 1),
           (13, 7, 'VISIT-EMR', 1), (14, 7, 'IMG-XRAY', 2)
)
INSERT INTO invoice_line (id, invoice_id, code, description, unit_amount, quantity, created_at)
SELECT ('16161616-0000-4000-8000-' || lpad(line.number::text, 12, '0'))::uuid,
       invoice.id, price.code, price.description, price.unit_amount, line.quantity, now()
FROM line
JOIN invoice ON invoice.id = ('15151515-0000-4000-8000-' || lpad(line.visit::text, 12, '0'))::uuid
JOIN price ON price.code = line.code
ON CONFLICT DO NOTHING;
