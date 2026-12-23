-- A patient's visits, newest first, one page at a time. It starts with the column the old index had,
-- so that one is no longer needed.
CREATE INDEX idx_encounter_patient_started ON encounter (patient_id, started_at);
DROP INDEX idx_encounter_patient_id;
