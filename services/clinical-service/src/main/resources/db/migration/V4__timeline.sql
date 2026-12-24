-- Everything that happened to a patient, as one list that can be sorted and paged. A view, so nothing is stored
-- twice. The indexes on encounter (patient_id, started_at) and on the encounter_id of the other two serve it.
-- A cancelled visit didn't take place, so it isn't here, and neither is anything that was written down in it.
CREATE VIEW timeline_entry AS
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
WHERE e.status <> 'CANCELLED';
