-- Whether the file carries the clinic's digital signature
ALTER TABLE stored_document ADD COLUMN signed boolean NOT NULL DEFAULT false;
