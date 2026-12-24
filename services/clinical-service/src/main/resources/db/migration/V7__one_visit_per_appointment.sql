-- Two clicks, or two people, must not start two visits for one appointment. A visit that was cancelled may be started
-- again, and visits without an appointment are not affected.
CREATE UNIQUE INDEX uq_encounter_appointment ON encounter (appointment_id) WHERE status <> 'CANCELLED';
