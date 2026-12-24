-- One login can send for several laboratory computers, and each of them numbers its messages from 1. So what MSH-3 and
-- MSH-4 say about the sender belongs to the key as well. Nobody wrote it down for the messages that are here already.
ALTER TABLE received_message
    ADD COLUMN application varchar(199) NOT NULL DEFAULT '',
    ADD COLUMN facility    varchar(199) NOT NULL DEFAULT '',
    DROP CONSTRAINT received_message_pkey,
    ADD PRIMARY KEY (sender, application, facility, control_id);
