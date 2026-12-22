-- One open encounter for ZAP to attack. scripts/dast.sh uses this ID for every UUID in the API spec.
INSERT INTO encounter (id, patient_id, practitioner_id, type, status, started_at, reason)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111',
        'AMBULATORY', 'IN_PROGRESS', now() - interval '1 day', 'dast');
