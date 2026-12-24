# Prescriptions

A practitioner prescribes a drug during a visit, and a pharmacist hands it out, refills included. Before a prescription is saved, the new drug is compared with everything else that the patient takes at the moment.

```mermaid
sequenceDiagram
    actor DR as Practitioner
    participant PHA as pharmacy-service
    participant CLIN as clinical-service
    participant TRM as terminology-service
    actor RX as Pharmacist
    DR->>PHA: POST /api/v1/prescriptions
    PHA->>CLIN: whose visit is it, and is it open?
    PHA->>TRM: is the code a drug? What does it do with the others?
    PHA-->>DR: 201 with warnings, or 422 with the reason
    RX->>PHA: POST /api/v1/prescriptions/{id}/dispense
    PHA-->>RX: the first time, or which refill
```

The patient and the practitioner come from the visit and never from the request, so a prescription can't end up with someone else.

## What the patient takes at the moment

The new drug is checked against:

- every `ACTIVE` prescription, whether somebody fetched it yet or not, and
- every `COMPLETED` one whose last supply isn't used up. A prescription without refills is completed when it is handed out, and that is just when the patient starts to take it.

`daysSupply` in the request says how many days one hand-out lasts, 1 to 365. When a pharmacist hands something out, the end is saved as `supply_until`: now plus those days, also if it was less than the prescribed quantity. Counting too long is the safe side. A refill that is fetched early is used after what is left, so it counts from the old `supply_until`. One that is fetched after the supply ran out counts from now. The same is true for a new prescription that renews the drug: it counts from the end of the old supply.

A `CANCELLED` prescription doesn't count, even if there is some of it left at home: cancelling means that the patient should stop.

## What the check decides

| terminology-service says | What happens |
|---|---|
| `CONTRAINDICATED`, never together | 422, and nothing is saved. `interactions` in the answer names both drugs, their ingredients and what can happen. Sent again with an `overrideReason`, and with the codes of the drugs that it is about in `overrideDrugs`, it is saved together with the reason |
| `MAJOR` or `MODERATE` | 201. They are listed in `warnings` |
| Nothing | 201 |
| It is down, or doesn't know one of the drugs | 503, and nothing is saved. An unchecked prescription is worse than a late one |

Only pairs with the new drug count. If two older drugs don't go together, someone decided that when the second one was prescribed. The same drug twice is a 409 while the first prescription is active. Once that one is completed, a new one is a normal renewal, also while some of the old supply is left.

A reason counts only for the drugs in `overrideDrugs`. If the check finds another one that must not be taken together with the new drug, the answer is a 422 again, with all of them: whoever wrote "stopped A last week" didn't know that a colleague has prescribed B meanwhile. The web app sends the codes of the drugs that the practitioner had on the page, and asks for a new reason when there are more.

The reason is a note between professionals. Practitioners and pharmacists see it, patients don't. If there is no contraindication, a reason that was sent anyway isn't kept.

The list of interactions is a small demo, see [terminology.md](terminology.md). **It is not for the care of real patients.**

## Two practitioners at the same moment

One prescribes nitroglycerin, the other sildenafil. Both checks would find nothing, because neither prescription is saved yet, and together the two drugs can kill.

A database constraint can't prevent this: PostgreSQL doesn't know which drugs act on each other. Holding a lock during the check isn't good either, because the check waits for another service. So the check runs without a lock, and the save looks again:

1. Read what the patient takes, and check the new drug against it.
2. Start a transaction and take the patient's lock, `pg_advisory_xact_lock`. The second practitioner waits here until the first one is saved.
3. Read it again. If it is the same as in step 1, save. If not, go back to step 1. A reason that came with the request doesn't cover what is found only now.

After three rounds the caller gets a 409. The lock belongs to PostgreSQL, so it also works between several copies of the service, and it ends with the transaction, even after a crash.

## Handing out

A prescription with 2 refills can be handed out three times: once, and then twice more. The last time makes it `COMPLETED`. A pharmacist can hand out less than was prescribed, for example when the shelf is nearly empty, but that also uses up one of the times.

Each request needs two things:

- the header `Idempotency-Key`, a new UUID for each time that something is handed out, and
- the `version` of the prescription that the pharmacist has on the screen.

The key is looked up first, so a repeated request gets its first answer although the version has moved on.

| Two requests | What happens |
|---|---|
| With the same key, such as a double click or a retry after a lost connection | It is handed out once, and both get the same answer |
| With the same key and another quantity | 400 for the second one |
| With different keys and the same version, such as two pharmacists who both have the prescription open | The first one wins. The other one gets a 409, nothing is handed out, and they see the new state when they open it again |
| The same, but so close together that both still find the old version | Also a 409: the save only works on the version that was read (`@Version`, optimistic locking) |

## Who may do what

| | Prescribe, cancel | Hand out | Read |
|---|---|---|---|
| Practitioner | yes | no | yes |
| Pharmacist | no | yes | yes |
| Patient | no | no | their own |
| Admin | no | no | no |

Kafka gets the facts `prescription.issued`, `prescription.dispensed` and `prescription.cancelled` on `healthpack.prescriptions`. They name the prescription, the patient, the practitioner and the visit, but not the drug, because a drug tells what someone suffers from. Who handed something out is the `actor` of its fact, and ends up in the audit log.

The patient also gets the prescription as a PDF, see [documents.md](documents.md).
