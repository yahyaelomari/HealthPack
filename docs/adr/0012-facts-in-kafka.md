# 12. A fact is published once, for everyone, and kept

**Context.** When an appointment is booked, the audit log has to record it, and later the dashboard, billing and the AI index want to know such things too. If scheduling-service told each of them, it would have to know them all and change for every new one. RabbitMQ doesn't fit either: a message is gone once its one receiver has handled it.

**Decision.** Services publish facts to Kafka: past tense, never changed, kept forever. Whoever is interested reads them at their own pace, and a new reader starts at the beginning.
- A fact is saved in the same transaction as its change, in `outbox_event`, and published afterwards. This is [ADR 8](0008-transactional-outbox.md) with a second table, so that a Kafka that is down doesn't hold up RabbitMQ.
- **One topic for each kind of record**, such as `healthpack.appointments`, and not one for each type of fact. Kafka keeps the order inside a partition only. The record's ID is the key, so everything about one appointment is in one partition, and "booked" is read before "cancelled".
- The relay publishes one fact, waits for Kafka's confirmation and only then takes the next. When one fails it stops there, so no fact overtakes an earlier one.
- The format is [CloudEvents](https://cloudevents.io) as JSON: `id`, `source`, `type`, `subject` and `time` have the names that other tools expect. `correlationid` and `actor`, the login behind the request, are ours.
- A fact holds IDs and never patient data. Everything in a topic is kept, and any service can read it.
- `platform/healthpack-proto/src/main/resources/events/` has an example of each type. The publisher's tests compare it with what the service really sends, and the readers' tests read it.

**Consequences.**
- A fact can arrive twice, after a crash between the confirmation and the delete. Every reader must recognise an ID it already handled.
- When a copy of the service dies while it publishes, its lock stays for two minutes, and the facts wait that long.
- Waiting for each confirmation allows some hundred facts a second for each service. That is far more than a clinic makes. With more, the relay could publish facts about different records at the same time.
- A fact that Kafka refuses, such as one that is too large, holds up its topic until someone looks at it. Skipping it would break the order without anyone noticing.
- Fields can be added to a type but never removed or given a new meaning, because the old facts are still there. A new meaning is a new type.
- The number of partitions is fixed at 6: with another number, a record's new facts would go to another partition than its old ones.
- The design diagrams name topics after types of facts, such as `appointment.booked`. Those names are now the types inside the topics.
