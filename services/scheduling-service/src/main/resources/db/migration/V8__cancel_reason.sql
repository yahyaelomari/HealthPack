-- Cancelling used to replace the reason the patient came with. What was written there is the reason for cancelling,
-- so it moves to a column of its own. The first reason of those rows is lost.
ALTER TABLE appointment ADD COLUMN cancel_reason varchar(500);
UPDATE appointment SET cancel_reason = coalesce(reason, 'Not recorded'), reason = NULL WHERE status = 'CANCELLED';
ALTER TABLE appointment ADD CONSTRAINT chk_appointment_cancel_reason CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL));
