-- Stripe knows a repeated request by its key, and gives it the first answer again for a day, also when that was an error
-- of its own. After such an error the next request needs a new key. This is the number of the one in use, saved before
-- Stripe hears it, so any copy of the service can go on with it. See docs/adr/0018-payment-saga.md
ALTER TABLE payment ADD COLUMN key_number integer NOT NULL DEFAULT 1 CHECK (key_number > 0);
