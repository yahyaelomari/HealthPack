-- Patients whose documents have to be read once more. A withdrawal erases everything, but the patient may have allowed
-- the assistant again before it was read. The row is written together with the erasure, and is gone once they are read.
CREATE TABLE read_again (
    patient_id uuid        PRIMARY KEY,
    -- Another one with each erasure. Whoever has read the documents removes the row only if nothing was erased since
    mark       uuid        NOT NULL,
    -- Later than now after a try that failed
    due_at     timestamptz NOT NULL
);
