-- That the results of a lab order are there. The values stay in lab-service, which owns them.
CREATE TABLE lab_report (
    -- The order's ID in lab-service. A fact can arrive twice, and the second one finds its row here already
    lab_order_id uuid PRIMARY KEY,
    encounter_id uuid        NOT NULL REFERENCES encounter (id),
    code         varchar(20) NOT NULL,
    display      text        NOT NULL,
    -- Null when nobody can say
    outcome      varchar(16),
    reported_at  timestamptz NOT NULL
);

CREATE INDEX idx_lab_report_encounter ON lab_report (encounter_id);

-- The same as in V5, with the lab reports added at the end. They are here even if the visit was cancelled later:
-- the blood was measured, and nobody may overlook what was found in it.
CREATE OR REPLACE VIEW timeline_entry AS
SELECT e.id,
       'VISIT'::varchar      AS kind,
       e.patient_id,
       e.id                  AS encounter_id,
       e.practitioner_id,
       e.started_at          AS happened_at,
       e.type                AS visit_type,
       e.status              AS status,
       NULL::varchar         AS code,
       e.reason::varchar     AS text,
       NULL::numeric         AS value,
       NULL::varchar         AS unit
FROM encounter e
WHERE e.status <> 'CANCELLED'
UNION ALL
SELECT o.id,
       'OBSERVATION',
       e.patient_id,
       e.id,
       e.practitioner_id,
       o.recorded_at,
       NULL,
       NULL,
       o.code,
       o.display,
       o.value,
       o.unit
FROM observation o
JOIN encounter e ON e.id = o.encounter_id
WHERE e.status <> 'CANCELLED'
UNION ALL
SELECT c.id,
       'CONDITION',
       e.patient_id,
       e.id,
       e.practitioner_id,
       c.recorded_at,
       NULL,
       c.clinical_status,
       c.code,
       c.display,
       NULL,
       NULL
FROM clinical_condition c
JOIN encounter e ON e.id = c.encounter_id
WHERE e.status <> 'CANCELLED'
UNION ALL
SELECT r.lab_order_id,
       'LAB_REPORT',
       e.patient_id,
       e.id,
       e.practitioner_id,
       r.reported_at,
       NULL,
       r.outcome,
       r.code,
       r.display,
       NULL,
       NULL
FROM lab_report r
JOIN encounter e ON e.id = r.encounter_id;
