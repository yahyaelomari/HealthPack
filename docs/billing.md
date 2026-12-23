# From a finished visit to an invoice

Nobody has to remember to write an invoice. When a visit is finished, it gets a draft by itself. An administrator adds what else was done and issues it, and then the patient sees it.

```mermaid
sequenceDiagram
    participant CLIN as clinical-service
    participant KAFKA as Kafka
    participant BIL as billing-service
    actor ADM as Administrator
    actor PAT as Patient
    CLIN->>KAFKA: encounter.finished
    KAFKA->>BIL: encounter.finished
    BIL->>CLIN: which type of visit? (gRPC)
    BIL->>BIL: draft with the price of the visit
    ADM->>BIL: POST /api/v1/invoices/{id}/lines
    ADM->>BIL: POST /api/v1/invoices/{id}/issue
    BIL->>KAFKA: invoice.issued
    PAT->>BIL: GET /api/v1/invoices?patientId=...
```

## The states

| State | Means | Can become |
|---|---|---|
| `DRAFT` | The administrator works on it. Only now can lines be added and removed | `ISSUED`, `VOID` |
| `ISSUED` | The patient has it. It has a number, a date and a due date, and its lines never change again | `VOID`, later `PAID` |
| `PAID` | Comes with the payments | |
| `VOID` | Nobody has to pay it. It keeps its number, because a missing number looks like a hidden invoice | |

## Who sees what

An administrator sees everything. A patient sees their own invoices once they were issued, so neither a draft nor a draft that was made void. Practitioners have no access: who treats a patient doesn't need to see whether the patient has paid.

## One invoice for each visit

A fact can arrive twice, and two copies of the service can read it at the same moment. So the table takes each visit only once (`uq_invoice_encounter`). A check in the code alone would lose that race. A void invoice counts too: the visit doesn't get a second one.

When clinical-service is down, Kafka brings the fact again until it works. A visit that clinical-service doesn't know is logged and passed over. If it has a type without a price, the draft is empty, so that an administrator notices.

The first time the service starts, it reads all facts from the beginning, and every visit that was ever finished gets a draft.

## Numbers without a gap

Invoices are numbered `2026-000001`, `2026-000002` and so on, from 1 in each year. The last number is a row in `invoice_counter`, and issuing raises it in the same transaction that issues the invoice.

- **Two at once:** the second transaction waits for that row until the first one ends, and then counts on. They can't get the same number.
- **One fails:** its change to the row is rolled back as well, so the next invoice gets that number.

A PostgreSQL sequence is the usual way to count. It never makes anyone wait, and that is why it leaves a gap when a transaction fails. The price here is that invoices are issued one after the other, each in a few milliseconds.

## Money

Amounts are whole cents with a currency, never a `double`: there, 0.1 + 0.2 isn't 0.3. An invoice has one currency for all its lines. A line copies its text and price from the price list, so a new price changes no invoice. The total isn't stored. It is always computed from the lines, in `Invoice.getTotal()`.

The prices are invented. They have codes of their own, such as `VISIT-AMB`, because the usual CPT codes belong to the American Medical Association. `GET /api/v1/invoices/prices` lists them.
