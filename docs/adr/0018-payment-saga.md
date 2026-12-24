# 18. A payment is saved step by step, and undone with a refund

**Context.** Paying an invoice changes data in two systems: ours and Stripe. No transaction covers both. The service can crash between any two steps, Stripe can stay silent, and its events arrive twice, late or in any order. Money must never disappear, and nobody must pay twice without getting it back.

**Decision.** billing-service coordinates a saga. Its whole state is one row in the table `payment`. Every step is a transaction of its own in our database, and none is open while Stripe thinks.

```mermaid
stateDiagram-v2
    [*] --> STARTED: the patient clicks
    STARTED --> WAITING: Stripe has a page
    WAITING --> PAID: the money arrived
    WAITING --> EXPIRED: nobody paid in 30 minutes
    WAITING --> REFUNDING: the money arrived, but the invoice can't take it
    REFUNDING --> REFUNDED: the money went back
    STARTED --> FAILED
    WAITING --> FAILED: 5 tries in an hour
    REFUNDING --> FAILED
```

| Step | Where | If it fails | Undone by |
|---|---|---|---|
| 1. Save `STARTED` | our database | Nothing has happened yet | `EXPIRED` |
| 2. Open a page | Stripe | No answer: ask again with the same key, and Stripe gives the same page. An error of Stripe's own: ask again with a new key | Closing the page |
| 3. The patient pays | Stripe | The page is closed after 30 minutes | A refund |
| 4. Invoice `PAID`, with the fact, the receipt and the message in the outboxes | our database, one transaction | Stripe sends the event again, and the job asks too | Never needed: it comes last |

- **The idempotency key is the payment's ID and a number,** and both are saved before Stripe is asked. So a second request opens no second page, also after a crash. The ID comes back in every event, so an event finds its payment even before Stripe's answer was saved.
- **An error of Stripe's own (5xx) needs a new key.** Stripe keeps the first answer to a key for a day, [an error included](https://docs.stripe.com/api/idempotent_requests), so with the old key the patient couldn't pay for an hour. Then the number goes up by one. If Stripe made a page in spite of its error, nobody ever saw its address: only the page that is saved is shown, and when the other one runs out, its event ends nothing.
- **A new key can't send money back twice.** Before each refund the service looks whether there is one already. It always sends back everything, and Stripe refuses to send back more than was paid. If that refusal comes (`charge_already_refunded`), the money went back since we looked, and the next look finds out how that refund stands.
- **Everything about one invoice happens one after the other.** Whoever changes the invoice, its payments or its claims first locks the invoice's row. So a payment, a void and an insurer's answer at the same moment can't miss each other.
- **The compensation is a refund.** The invoice can't take the money if it is void, paid already, waiting for an insurer, or if the sum differs.
- **A scheduled job goes on with what is stuck.** It asks Stripe what really happened and never guesses. After 5 tries in an hour the payment is `FAILED`, with an error in the log, and `GET /api/v1/payments?status=FAILED` shows it. If money arrives for it after all, it still counts.
- **A void first closes the page.** If somebody paid in that moment, the void is refused.
- **Stripe learns as little as possible:** the invoice's number, the amount, the payment's ID, and the invoice's ID in the address where the patient comes back to. Both IDs are random. Nothing says who the patient is or what the visit was about.

**Why not something simpler?**
- *Mark the invoice as paid when the patient comes back from Stripe's page.* The patient can close the browser too early, or type in that address without paying.
- *Trust the events alone.* One that never arrives would leave a paid invoice open for ever.
- *A saga framework.* There is one saga, with two systems. A table and a job are less to learn, and the state can be read with one query.

**Consequences.**
- Only cards are accepted. A bank transfer can take days, and the saga would need another state for that time.
- A patient who closes the page blocks a claim to an insurer for up to 30 minutes.
- Money that has to go back leaves with the next run of the job, up to 30 seconds later, because the event has to be answered quickly.
- `FAILED` has no way back in our API. Somebody looks at the payment in Stripe's dashboard and finishes it there.
- When Stripe is down, an invoice with an open payment can't be made void, because nobody knows whether the patient has paid.
