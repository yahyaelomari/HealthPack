-- Invented people. Pat Jones is the patient behind the login pat.jones.
INSERT INTO patient (id, mrn, first_name, last_name, birth_date, gender, status, deceased_date, email, phone, address_line1, address_city, address_postal_code, address_country_code)
VALUES
       ('bbbbbbbb-0000-4000-8000-000000000001', 'P-DEMO-001', 'Pat', 'Jones', '1984-05-17', 'OTHER', 'ACTIVE', NULL, 'pat.jones@example.com', '+1 555 0101', '7 Example Street', 'Sampletown', '00001', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000002', 'P-DEMO-002', 'Amina', 'Berrada', '1991-11-02', 'FEMALE', 'ACTIVE', NULL, 'amina.berrada@example.com', '+1 555 0102', '14 Example Street', 'Sampletown', '00002', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000003', 'P-DEMO-003', 'Lucas', 'Moreau', '1976-03-28', 'MALE', 'ACTIVE', NULL, 'lucas.moreau@example.com', '+1 555 0103', '21 Example Street', 'Sampletown', '00003', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000004', 'P-DEMO-004', 'Ingrid', 'Solberg', '1958-08-09', 'FEMALE', 'ACTIVE', NULL, 'ingrid.solberg@example.com', '+1 555 0104', '28 Example Street', 'Sampletown', '00004', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000005', 'P-DEMO-005', 'Mateo', 'Rivas', '2016-01-22', 'MALE', 'ACTIVE', NULL, 'mateo.rivas@example.com', '+1 555 0105', '35 Example Street', 'Sampletown', '00005', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000006', 'P-DEMO-006', 'Chloe', 'Bennett', '2019-06-14', 'FEMALE', 'ACTIVE', NULL, 'chloe.bennett@example.com', '+1 555 0106', '42 Example Street', 'Sampletown', '00006', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000007', 'P-DEMO-007', 'Omar', 'Haddad', '1969-12-05', 'MALE', 'ACTIVE', NULL, 'omar.haddad@example.com', '+1 555 0107', '49 Example Street', 'Sampletown', '00007', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000008', 'P-DEMO-008', 'Yuki', 'Tanabe', '1998-07-30', 'FEMALE', 'ACTIVE', NULL, 'yuki.tanabe@example.com', '+1 555 0108', '56 Example Street', 'Sampletown', '00008', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000009', 'P-DEMO-009', 'Samuel', 'Okoro', '1987-02-11', 'MALE', 'ACTIVE', NULL, 'samuel.okoro@example.com', '+1 555 0109', '63 Example Street', 'Sampletown', '00009', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000010', 'P-DEMO-010', 'Elena', 'Petrova', '1949-10-19', 'FEMALE', 'ACTIVE', NULL, 'elena.petrova@example.com', '+1 555 0110', '70 Example Street', 'Sampletown', '00010', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000011', 'P-DEMO-011', 'Noah', 'Lindqvist', '2003-04-25', 'MALE', 'INACTIVE', NULL, 'noah.lindqvist@example.com', '+1 555 0111', '77 Example Street', 'Sampletown', '00011', 'US'),
       ('bbbbbbbb-0000-4000-8000-000000000012', 'P-DEMO-012', 'Rosa', 'Almeida', '1938-09-03', 'FEMALE', 'DECEASED', '2025-03-12', 'rosa.almeida@example.com', '+1 555 0112', '84 Example Street', 'Sampletown', '00012', 'US'),
       -- Amina Berrada registered twice, once with a typo
       ('bbbbbbbb-0000-4000-8000-000000000013', 'P-DEMO-013', 'Amina', 'Berada', '1991-11-02', 'FEMALE', 'MERGED', NULL, NULL, '+1 555 0102', '14 Example Street', 'Sampletown', '00002', 'US')
ON CONFLICT DO NOTHING;
