-- One practitioner with daily hours and an appointment tomorrow for ZAP to attack. scripts/dast.sh uses
-- this ID for every UUID in the API spec.
INSERT INTO practitioner (id, npi, full_name, specialty)
VALUES ('11111111-1111-4111-8111-111111111111', '1111111111', 'Dr. Invented', 'CARDIOLOGY');

INSERT INTO availability_rule (id, practitioner_id, day_of_week, start_time, end_time, slot_minutes)
SELECT gen_random_uuid(), '11111111-1111-4111-8111-111111111111', day, '08:00', '18:00', 30
FROM unnest(ARRAY['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']) AS day;

INSERT INTO appointment (id, practitioner_id, patient_id, slot_start, slot_end, status, reason)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111',
        date_trunc('day', now()) + interval '33 hours', date_trunc('day', now()) + interval '33 hours 30 minutes', 'REQUESTED', 'dast');
