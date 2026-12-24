-- 20 practitioners who work every day from 8:00 to 18:00, 100,000 appointments of the last months, a full day today,
-- and every second time of the next three weeks taken. :zone is the clinic's time zone.
INSERT INTO practitioner (id, npi, full_name, specialty)
SELECT ('cccccccc-2000-4000-8000-' || lpad(number::text, 12, '0'))::uuid, 'LOAD-' || number, 'Dr. Load ' || number, 'GENERAL_PRACTICE'
FROM generate_series(101, 120) AS number
ON CONFLICT DO NOTHING;

INSERT INTO availability_rule (id, practitioner_id, day_of_week, start_time, end_time, slot_minutes)
SELECT md5(practitioner.id || day)::uuid, practitioner.id, day, '08:00', '18:00', 15
FROM practitioner,
     unnest(ARRAY['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']) AS day
WHERE npi LIKE 'LOAD-%'
ON CONFLICT DO NOTHING;

-- ahead: days from today. place: which quarter of an hour after 8:00
WITH plan AS (
    SELECT -past AS ahead, place, 'COMPLETED' AS status
    FROM generate_series(1, 250) AS past, generate_series(0, 38, 2) AS place
    UNION ALL
    SELECT 0, place, 'CONFIRMED'
    FROM generate_series(0, 38, 2) AS place
    UNION ALL
    SELECT ahead, place, 'CONFIRMED'
    FROM generate_series(1, 21) AS ahead, generate_series(0, 38, 2) AS place
),
numbered AS (
    SELECT practitioner, ahead, status, row_number() OVER (ORDER BY ahead, place, practitioner) AS number,
           ((now() AT TIME ZONE :'zone')::date + ahead + time '08:00' + place * interval '15 minutes') AT TIME ZONE :'zone' AS starts
    FROM plan, generate_series(101, 120) AS practitioner
)
INSERT INTO appointment (id, practitioner_id, patient_id, slot_start, slot_end, status, reason, remind_at)
SELECT ('dddddddd-2000-4000-8000-' || lpad(number::text, 12, '0'))::uuid,
       ('cccccccc-2000-4000-8000-' || lpad(practitioner::text, 12, '0'))::uuid,
       ('bbbbbbbb-2000-4000-8000-' || lpad((10001 + number % 5000)::text, 12, '0'))::uuid,
       starts,
       starts + interval '15 minutes',
       status,
       'Invented for a load test',
       CASE WHEN starts > now() + interval '24 hours' THEN starts - interval '24 hours' END
FROM numbered
ON CONFLICT DO NOTHING;

-- What an earlier run booked for the coming weeks, or there would soon be no free time left
DELETE FROM appointment
WHERE reason = 'Invented for a load test' AND id::text NOT LIKE 'dddddddd-2000-%' AND slot_start < now() + interval '60 days';

-- Writes down every time a copy of the service takes the lock of a scheduled job, and when it gives it back
CREATE TABLE IF NOT EXISTS load_job_run (
    number bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name   text      NOT NULL,
    copy   text      NOT NULL,
    began  timestamp NOT NULL,
    ended  timestamp NOT NULL
);
ALTER TABLE load_job_run OWNER TO scheduling;
CREATE OR REPLACE FUNCTION load_write_down_job() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.locked_at <> OLD.locked_at THEN
        INSERT INTO load_job_run (name, copy, began, ended) VALUES (NEW.name, NEW.locked_by, NEW.locked_at, NEW.lock_until);
    ELSE
        UPDATE load_job_run SET ended = NEW.lock_until
        WHERE number = (SELECT max(number) FROM load_job_run WHERE name = NEW.name AND copy = NEW.locked_by);
    END IF;
    RETURN NULL;
END
$$;
CREATE OR REPLACE TRIGGER load_write_down_job AFTER UPDATE ON shedlock
    FOR EACH ROW EXECUTE FUNCTION load_write_down_job();
CREATE INDEX IF NOT EXISTS load_job_run_of_copy ON load_job_run (name, copy, number);
