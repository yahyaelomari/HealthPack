-- When to remind the patient. NULL once that has happened, or when no reminder is needed.
ALTER TABLE appointment ADD COLUMN remind_at timestamptz;

UPDATE appointment SET remind_at = slot_start - interval '24 hours'
WHERE status IN ('REQUESTED', 'CONFIRMED') AND slot_start > now() + interval '24 hours';

-- Only the reminders still to come, so looking for the ones that are due stays quick
CREATE INDEX idx_appointment_remind_at ON appointment (remind_at) WHERE remind_at IS NOT NULL;
