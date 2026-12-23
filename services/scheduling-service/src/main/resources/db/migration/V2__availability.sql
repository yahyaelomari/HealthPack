-- When a practitioner can be booked, week after week. Times are the clinic's local time, not UTC:
-- "Monday 9:00" has to stay 9:00 when the clocks change.
CREATE TABLE availability_rule (
    id              uuid PRIMARY KEY,
    practitioner_id uuid        NOT NULL REFERENCES practitioner (id),
    day_of_week     varchar(9)  NOT NULL,
    start_time      time        NOT NULL,
    end_time        time        NOT NULL,
    slot_minutes    integer     NOT NULL,

    CONSTRAINT chk_availability_order CHECK (end_time > start_time),
    CONSTRAINT chk_availability_slot_minutes CHECK (slot_minutes BETWEEN 5 AND 240),

    -- Overlapping hours on one day would offer the same minutes twice. Postgres has no range type
    -- for a time of day, so the range is in seconds since midnight.
    CONSTRAINT no_overlapping_hours EXCLUDE USING gist (
        practitioner_id WITH =,
        day_of_week WITH =,
        int4range(extract(epoch FROM start_time)::int, extract(epoch FROM end_time)::int) WITH &&
    )
);
