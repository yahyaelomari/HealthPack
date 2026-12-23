-- The two lists people open all day: a practitioner's appointments of one day, and a patient's own,
-- newest first. Each index starts with the column the old one had, so the old ones are no longer needed.
CREATE INDEX idx_appointment_practitioner_start ON appointment (practitioner_id, slot_start);
CREATE INDEX idx_appointment_patient_start ON appointment (patient_id, slot_start);
DROP INDEX idx_appointment_practitioner_id;
DROP INDEX idx_appointment_patient_id;
