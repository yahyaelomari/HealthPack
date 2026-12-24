# Documents

document-service makes the PDFs that a patient can keep: appointment confirmations, lab reports, prescriptions, invoices and receipts. Nobody asks for them by hand. The service where something happened sends a command, and a minute later the document is in the patient's list.

```mermaid
sequenceDiagram
    participant LAB as lab-service
    participant MQ as RabbitMQ
    participant DOC as document-service
    participant OTHER as patient- and scheduling-service
    participant S3 as Object storage
    participant KAFKA as Kafka
    participant AI as ai-service
    LAB->>LAB: save the results and the command
    LAB->>MQ: pdf.render
    MQ->>DOC: pdf.render
    DOC->>OTHER: the names (gRPC)
    DOC->>DOC: make the PDF and sign it
    DOC->>S3: the file
    DOC->>KAFKA: document.stored
    AI->>DOC: what does it say? (gRPC)
```

## The types

| Type | Who asks for it | When |
|---|---|---|
| `APPOINTMENT_CONFIRMATION` | scheduling-service | An appointment is confirmed, or a confirmed one is moved |
| `LAB_REPORT` | lab-service | The results of an order are saved |
| `PRESCRIPTION` | pharmacy-service | A prescription is issued |
| `INVOICE` | billing-service | An invoice is issued |
| `RECEIPT` | billing-service | The patient has paid |

The command leaves through the sender's outbox, so it is sent if, and only if, the change was saved. `platform/healthpack-proto/src/main/resources/messages/` has an example of each. The sender's test and document-service's test both read it.

Each command has a key, such as `invoice:` and the ID of the invoice, and there is one document for each key. [ADR 10](adr/0010-documents-made-once.md) explains how that works with several copies of the service, and what happens to a command that fails.

A document never changes. A prescription that is cancelled later and an invoice that is made void keep theirs, as on paper. The web app shows the status next to it.

## What is in the file

The command has the patient's ID and never their name. The names of the patient and the practitioner are looked up when the PDF is made; only the appointment confirmation brings the practitioner's name along. While patient-service or scheduling-service is down, the command waits and comes again.

The files are PDF/A-2a: the fonts are inside, so they look the same in thirty years, and headings and tables are marked for screen readers. A long table repeats its head on each page. A value that isn't normal is red and also says so in words, because not everyone sees the colour. Amounts arrive as whole cents. A command without an amount is refused, and never printed as €0.00.

## Who sees what

| | Patient, their own | Practitioner | Admin | Pharmacist |
|---|---|---|---|---|
| Appointment confirmation | yes | yes | yes | no |
| Lab report | yes | yes | no | no |
| Prescription | yes | yes | no | yes |
| Invoice, receipt | yes | no | yes | no |

The list leaves out what the caller may not see, and doesn't count it in the total either. A link to such a document is a 404, as if it didn't exist. Someone who works at the clinic and is a patient there too, with the same login, sees all of their own documents, and of others only what their work needs. The table is `DocumentAccess` in the code, and `DocumentAccessTest` tries each cell.

An administrator also has the list of jobs, `GET /api/v1/documents/jobs`, to find what failed. It names the patient's ID and the type, but not what the document says.

## What a document says, for other services

`DocumentTextService` on port 9510 gives the text of a document, page by page. Only another service can ask. The text is read from the PDF each time, and is neither stored nor logged, so there is one place that has it. The answer also says who is named in the document besides the patient, because ai-service takes the names out before the text leaves the clinic.

| The file | Answer |
|---|---|
| Is there | The text of each page |
| Is lost, or was changed in the storage | `INTERNAL`. Asking again doesn't help |
| Can't be fetched, because the storage is down | `UNAVAILABLE`. Ask again later |
| Names a practitioner, and scheduling-service can't say who that is right now | `UNAVAILABLE`. Ask again later |

It never answers with an empty text when something is wrong: that would look like a document that says nothing. A change is noticed because the fingerprint (SHA-256) of the file is in the database.

A new document is announced on the Kafka topic `healthpack.documents` as `document.stored`, with its ID, its type and the patient's ID. A service that starts from nothing asks `ListDocuments` for everything that is already there.
