-- Where a practitioner can be reached at work, for what can't wait, such as a dangerous lab value. Only
-- administrators see it. The phone number has its country code.
ALTER TABLE practitioner
    ADD COLUMN email varchar(254),
    ADD COLUMN phone varchar(32);
