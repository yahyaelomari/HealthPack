# From a finished visit to a paid invoice

Nobody has to remember to write an invoice. When a visit is finished, it gets a draft by itself. An administrator adds what else was done and issues it. Then the patient sees it and pays online, or an insurer does.

```mermaid
sequenceDiagram
    participant CLIN as clinical-service
    participant KAFKA as Kafka
    participant BIL as billing-service
    actor ADM as Administrator
    actor PAT as Patient
    participant STRIPE as Stripe
    CLIN->>KAFKA: encounter.finished
    KAFKA->>BIL: encounter.finished
    BIL->>CLIN: which type of visit? (gRPC)
    BIL->>BIL: draft with the price of the visit
    ADM->>BIL: POST /api/v1/invoices/{id}/lines
    ADM->>BIL: POST /api/v1/invoices/{id}/issue
    BIL->>KAFKA: invoice.issued
    PAT->>BIL: POST /api/v1/invoices/{id}/payments
    BIL->>PAT: the address of Stripe's page
    PAT->>STRIPE: pays
    STRIPE->>BIL: POST /api/v1/webhooks/stripe
    BIL->>KAFKA: invoice.paid
```

## The states

| State | Means | Can become |
|---|---|---|
| `DRAFT` | The administrator works on it. Only now can lines be added and removed | `ISSUED`, `VOID` |
| `ISSUED` | The patient has it. It has a number, a date and a due date, and its lines never change again | `PAID`, `VOID` |
| `PAID` | The patient paid, or insurers took over everything | |
| `VOID` | Nobody has to pay it. It keeps its number, because a missing number looks like a hidden invoice | |

## Who sees what

An administrator sees everything. A patient sees their own invoices once they were issued, so neither a draft nor a draft that was made void. Practitioners have no access: who treats a patient doesn't need to see whether the patient has paid.

## Paying

The patient pays on a page of Stripe, so the number of a card never reaches HealthPack. Stripe gets the number of the invoice, the amount and two random IDs, and nothing about the patient or the visit. One ID is the payment's. The other is the invoice's, in the address where Stripe sends the patient back to. The page is open for 30 minutes, and a second click gives the same one. Stripe then reports what happened. Its signature proves that it was Stripe, and each event counts once.

When the money is there, document-service is asked for a receipt and notification-service for a message to the patient. If the invoice can't take the money, for example because it was paid twice, it goes back by itself. [ADR 18](adr/0018-payment-saga.md) explains how that survives a crash at any point. Payments that need a person: `GET /api/v1/payments?status=FAILED`.

Stripe refuses card payments below 0.50 EUR. If an insurer leaves less than that, paying answers 409 and tells the patient to ask the clinic, who can make the invoice void. The limit is `SMALLEST_CARD_PAYMENT`, in cents, because other currencies have other limits.

**To set it up:** `STRIPE_API_KEY` (a test key) and `STRIPE_WEBHOOK_SECRET`. In Stripe, create an event destination with the payload style "snapshot", for `checkout.session.completed`, `checkout.session.async_payment_succeeded` and `checkout.session.expired`. Without the key everything else works, and paying answers 503.

## Insurers

An administrator sends a claim (`POST /api/v1/invoices/{id}/claims`) and enters the answer later (`POST /api/v1/claims/{id}/answer`). What the insurer pays lowers `amountDue`. While a claim waits for its answer, the patient can't pay, because nobody knows how much is left. `GET /api/v1/claims/{id}/fhir` gives the claim in FHIR R4. The member number is personal, so it is in no log and in no fact.

## One invoice for each visit

A fact can arrive twice, and two copies of the service can read it at the same moment. So the table takes each visit only once (`uq_invoice_encounter`). A check in the code alone would lose that race. A void invoice counts too: the visit doesn't get a second one.

When clinical-service is down, Kafka brings the fact again until it works. The first time the service starts, it reads all facts from the beginning, and every visit that was ever finished gets a draft.

## Numbers without a gap

Invoices are numbered `2026-000001`, `2026-000002` and so on, from 1 in each year. The last number is a row in `invoice_counter`, and issuing raises it in the same transaction. A second one waits for that row and counts on. When one fails, its change to the row is rolled back too, and the next invoice gets that number. A PostgreSQL sequence never makes anyone wait, but it leaves a gap when a transaction fails.

## Money

Amounts are whole cents with a currency, never a `double`: there, 0.1 + 0.2 isn't 0.3. An invoice has one currency for all its lines. It comes from `BILLING_CURRENCY`, and the price list has to be in the same one. If they differ, the service doesn't start and says what to change, because otherwise no visit would get an invoice. A line copies its text and price from the price list, so a new price changes no invoice. The total isn't stored but computed from the lines, in `Invoice.getTotal()`.

The prices are invented. They have codes of their own, such as `VISIT-AMB`, because the usual CPT codes belong to the American Medical Association. `GET /api/v1/invoices/prices` lists them.
