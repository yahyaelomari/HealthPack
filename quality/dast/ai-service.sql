-- An answered question of the patient of pat.jones, as identity-service.sql links them. scripts/dast.sh uses this ID for
-- every UUID in the API spec. Run it as scripts/dast.sh ai-service pat.jones, because nobody but a patient gets in.
INSERT INTO rag_query (id, patient_id, question, answer, citations, model, input_tokens, cache_read_tokens, output_tokens,
                       asked_at, answered_at)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', 'dast', 'Invented answer.',
        '[{"documentId": "11111111-1111-4111-8111-111111111111", "page": 1, "quote": "invented"}]', 'claude-opus-5-6',
        412, 780, 57, now() - interval '1 hour', now() - interval '1 hour');
