-- How far a value is from normal. Empty when nobody can say: no reference range, and no word from the laboratory.
ALTER TABLE lab_result ADD COLUMN flag varchar(16)
    CHECK (flag IN ('NORMAL', 'LOW', 'HIGH', 'CRITICAL_LOW', 'CRITICAL_HIGH'));

-- One patient's course of one value, newest first
ALTER TABLE lab_result ADD COLUMN patient_id uuid;
UPDATE lab_result SET patient_id = lab_order.patient_id FROM lab_order WHERE lab_order.id = lab_result.lab_order_id;
ALTER TABLE lab_result ALTER COLUMN patient_id SET NOT NULL;
CREATE INDEX idx_lab_result_patient ON lab_result (patient_id, code, measured_at DESC);

-- Beyond these limits a patient is in danger now, and somebody has to hear about it at once. Laboratories mark such
-- values themselves, but not all of them do. Common adult limits, for this demo. NOT for the care of real patients.
CREATE TABLE critical_limit (
    code       varchar(32) NOT NULL,
    unit       varchar(32) NOT NULL,
    below      numeric,
    above      numeric,
    PRIMARY KEY (code, unit),
    CONSTRAINT chk_critical_limit CHECK (below IS NOT NULL OR above IS NOT NULL),
    CONSTRAINT chk_critical_limit_order CHECK (below < above)
);

INSERT INTO critical_limit (code, unit, below, above) VALUES
    ('2823-3', 'mmol/L', 2.5, 6.2),    -- potassium
    ('2951-2', 'mmol/L', 120, 160),    -- sodium
    ('2345-7', 'mg/dL', 45, 450),      -- glucose
    ('2339-0', 'mg/dL', 45, 450),      -- glucose in whole blood
    ('17861-6', 'mg/dL', 6.5, 13),     -- calcium
    ('2028-9', 'mmol/L', 10, 40),      -- carbon dioxide
    ('2160-0', 'mg/dL', NULL, 7.4),    -- creatinine
    ('718-7', 'g/dL', 7, 20),          -- hemoglobin
    ('4544-3', '%', 20, 60),           -- hematocrit
    ('6690-2', '10*3/uL', 2, 30),      -- leukocytes
    ('777-3', '10*3/uL', 20, 1000),    -- platelets
    ('6301-6', 'INR', NULL, 5),        -- INR
    ('1975-2', 'mg/dL', NULL, 15);     -- bilirubin
