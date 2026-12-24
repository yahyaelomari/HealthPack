# What a patient allows

The AI assistant answers questions about a patient's documents. It may read them only while the patient allows it, and the patient can take that back at any moment. identity-service keeps track of it.

```mermaid
sequenceDiagram
    actor PAT as Patient
    participant IDS as identity-service
    participant AI as ai-service
    participant KAFKA as Kafka
    PAT->>IDS: PUT /api/v1/consents/AI_ASSISTANT
    IDS-->>KAFKA: consent.granted
    AI->>IDS: gRPC CheckConsent
    IDS-->>AI: granted
    PAT->>IDS: DELETE /api/v1/consents/AI_ASSISTANT
    IDS-->>KAFKA: consent.withdrawn
    AI->>IDS: gRPC CheckConsent
    IDS-->>AI: not granted
```

## Who may do what

| | Patient | Practitioner, administrator | Another service |
|---|---|---|---|
| See what is allowed now, and the history | Their own | Of every patient | No |
| Allow it or take it back | Their own | No | No |
| Ask with `CheckConsent` | No | No | Yes |

Nobody can decide for a patient. The request has no patient ID in it: identity-service takes the patient that the login is linked to. Without a link the answer is 403, and the clinic has to link the login first. A practitioner who is also a patient here needs both roles, and decides for themselves only.

## The history stays

Every time a patient allows something, the table `consent` gets a new row. Taking it back sets `withdrawn_at` on that row, and nothing is ever deleted or overwritten. So the table can always answer "was it allowed on that day?". Which login did it is in the audit log.

A patient has at most one open row for each scope. A unique index makes sure of that, and not a check in the code: two clicks at the same moment would both pass such a check. The second click waits for the first and then changes nothing. Doing something twice is harmless and publishes nothing.

## Asking

A service asks right before it reads a document, every time, and doesn't keep a yes. `CheckConsent` reads the database and no cache, so a consent that was just withdrawn no longer counts. The index of open rows makes that a very small query.

| Answer | Means |
|---|---|
| `granted = true` | The patient allows it now |
| `granted = false` | They never allowed it, took it back, or don't exist |
| `INVALID_ARGUMENT` | The ID is malformed, or the scope is missing or unknown |
| No answer | Nobody knows, so it counts as a no |

The facts `consent.granted` and `consent.withdrawn` on the topic `healthpack.consents` are for the audit log, and for any service that wants to react to a change. They arrive a second or two later, so they never replace the question.

The key of these facts is the patient, and the consent's own ID is in the data. Kafka keeps the order only among facts with the same key. With the consent as the key, a new yes could be read before the withdrawal that came first.

## Another scope

`AI_ASSISTANT` is the only one so far. A new one needs a value in `identity.proto`, a value in `ConsentScope`, and a migration for the check on the column `scope`.
