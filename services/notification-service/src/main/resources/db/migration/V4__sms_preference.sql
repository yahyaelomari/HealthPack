-- Off unless the patient asks for it: a text message costs money, and phones are shared more than mailboxes
ALTER TABLE notification_preference ADD COLUMN sms_enabled boolean NOT NULL DEFAULT false;
