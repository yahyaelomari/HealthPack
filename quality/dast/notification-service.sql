-- One waiting message for ZAP to find in the list, and the preferences of its recipient.
-- scripts/dast.sh uses this ID for every UUID in the API spec.
INSERT INTO notification_request (id, dedupe_key, recipient_type, recipient_id, template, priority, variables, status, next_attempt_at)
VALUES ('11111111-1111-4111-8111-111111111111', 'dast', 'PATIENT', '11111111-1111-4111-8111-111111111111',
        'APPOINTMENT_BOOKED', 'ROUTINE', '{}', 'PENDING', now());
INSERT INTO notification_preference (recipient_id, email_enabled, quiet_start, quiet_end, time_zone)
VALUES ('11111111-1111-4111-8111-111111111111', true, '22:00', '07:00', 'Europe/Paris');
