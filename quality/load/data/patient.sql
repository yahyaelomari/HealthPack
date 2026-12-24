-- 5000 invented patients. The first 100 have a login. Loading this twice changes nothing, as in the other files here.
INSERT INTO patient (id, mrn, first_name, last_name, birth_date, gender, status, email)
SELECT ('bbbbbbbb-2000-4000-8000-' || lpad(number::text, 12, '0'))::uuid,
       'P-LOAD-' || number,
       'Load',
       'Patient ' || number,
       date '1940-01-01' + (number * 7 % 28000),
       'OTHER',
       'ACTIVE',
       'patient' || number || '@load.example'
FROM generate_series(10001, 15000) AS number
ON CONFLICT DO NOTHING;
