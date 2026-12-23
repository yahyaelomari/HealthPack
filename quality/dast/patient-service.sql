-- One invented patient for ZAP to attack. scripts/dast.sh uses this ID for every UUID in the API spec.
INSERT INTO patient (id, mrn, first_name, last_name, birth_date, gender, status)
VALUES ('11111111-1111-4111-8111-111111111111', 'P-DAST-0001', 'Invented', 'Patient', '1990-01-01', 'FEMALE', 'ACTIVE');
