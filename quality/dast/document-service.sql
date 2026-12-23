-- One finished document and its job for ZAP to find. scripts/dast.sh uses this ID for every UUID in the API spec.
INSERT INTO document_job (id, idempotency_key, type, patient_id, content, status, attempts)
VALUES ('11111111-1111-4111-8111-111111111111', 'dast', 'APPOINTMENT_CONFIRMATION',
        '11111111-1111-4111-8111-111111111111', '{}', 'COMPLETE', 1);
INSERT INTO stored_document (id, job_id, type, patient_id, object_key, sha256, size_bytes, page_count, signed)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', 'APPOINTMENT_CONFIRMATION',
        '11111111-1111-4111-8111-111111111111', 'dast.pdf', repeat('0', 64), 1, 1, false);
