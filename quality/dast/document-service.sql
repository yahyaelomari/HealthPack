-- Finished documents and their jobs for ZAP to find. scripts/dast.sh uses the ID 1111... for every UUID in the API spec,
-- so that is the document it opens. The invoice is there because a practitioner must not see it in the list.
INSERT INTO document_job (id, idempotency_key, type, patient_id, content, status, attempts)
VALUES ('11111111-1111-4111-8111-111111111111', 'dast', 'APPOINTMENT_CONFIRMATION',
        '11111111-1111-4111-8111-111111111111', '{}', 'COMPLETE', 1),
       ('22222222-2222-4222-8222-222222222222', 'dast-report', 'LAB_REPORT',
        '11111111-1111-4111-8111-111111111111', '{}', 'COMPLETE', 1),
       ('33333333-3333-4333-8333-333333333333', 'dast-invoice', 'INVOICE',
        '11111111-1111-4111-8111-111111111111', '{}', 'COMPLETE', 1);
INSERT INTO stored_document (id, job_id, type, patient_id, object_key, sha256, size_bytes, page_count, signed)
VALUES ('11111111-1111-4111-8111-111111111111', '11111111-1111-4111-8111-111111111111', 'APPOINTMENT_CONFIRMATION',
        '11111111-1111-4111-8111-111111111111', 'dast.pdf', repeat('0', 64), 1, 1, false),
       ('22222222-2222-4222-8222-222222222222', '22222222-2222-4222-8222-222222222222', 'LAB_REPORT',
        '11111111-1111-4111-8111-111111111111', 'dast-report.pdf', repeat('0', 64), 1, 1, false),
       ('33333333-3333-4333-8333-333333333333', '33333333-3333-4333-8333-333333333333', 'INVOICE',
        '11111111-1111-4111-8111-111111111111', 'dast-invoice.pdf', repeat('0', 64), 1, 1, false);
