-- Brings the table concept up to date with a new release. scripts/terminology-data.sh runs this, in one transaction,
-- after it has filled the two temporary tables:
--   incoming (code, category, display)       every code of the release
--   incoming_ingredient (drug, ingredient)   only for RxNorm
-- and set the variable "system".

-- A download that broke off must not withdraw every code it is missing
SELECT set_config('healthpack.incoming', count(*)::text, true) AS incoming FROM incoming \gset
DO $$
BEGIN
    IF current_setting('healthpack.incoming')::int < 10000 THEN
        RAISE EXCEPTION 'only % codes: this is not a complete release', current_setting('healthpack.incoming');
    END IF;
END
$$;

INSERT INTO concept (system, code, category, display)
SELECT :'system', code, category, display
FROM incoming
ON CONFLICT (system, code) DO UPDATE
    SET category = EXCLUDED.category, display = EXCLUDED.display, active = true
    WHERE (concept.category, concept.display, concept.active)
        IS DISTINCT FROM (EXCLUDED.category, EXCLUDED.display, true);

-- Old records still use these codes, so they stay, but nobody can choose them any more
UPDATE concept
SET active = false
WHERE system = :'system' AND active AND NOT EXISTS (SELECT FROM incoming WHERE incoming.code = concept.code);

INSERT INTO drug_ingredient (drug, ingredient)
SELECT drug, ingredient
FROM incoming_ingredient
ON CONFLICT DO NOTHING;

SELECT format('%s: %s codes, %s of them withdrawn', :'system', count(*), count(*) FILTER (WHERE NOT active))
FROM concept
WHERE system = :'system';
