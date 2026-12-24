# Seeing what the services do

Every service sends its traces and metrics to one container (`observability` in `infra/docker-compose.yml`), and Grafana shows them on `http://localhost:3000`. Nothing in there says anything about a patient: [ADR 7](adr/0007-no-patient-data-in-telemetry.md).

## The dashboard

**HealthPack services**, from `infra/grafana/healthpack.json`: requests, errors, the slowest calls over REST and gRPC, who calls whom, slow or failed requests to click on, database connections, memory, services left alone, and waiting messages.

To follow one request, take the `X-Correlation-Id` from the answer. It is in the log lines of every service that had a part in it.

## The alerts

`infra/grafana/alerts.yaml` holds the rules. An alert is an email: in development it lands in Mailpit (`http://localhost:8025`), on a server at the address from the settings. The same alert is repeated after 12 hours at the earliest.

| Alert | It fires when | What to do |
|---|---|---|
| A service has gone silent | it reported within the last day and hasn't for 7 minutes | Look at its container and its last log lines. In development: you stopped it, so ignore this |
| Requests are failing | over 5% of a service's requests, and more than 5, ended in an error of ours within 5 minutes | Open "Slow or failed requests" on the dashboard and follow one |
| Requests are slow | one in twenty takes over 2 seconds, for 10 minutes | The trace shows which step takes the time |
| A service is left alone because it doesn't answer | a circuit breaker opened ([ADR 19](adr/0019-leave-a-failing-service-alone.md)) | Look at the service that is named second |
| Messages are not being sent | the oldest message of an outbox is over 2 minutes old | RabbitMQ or Kafka is down. When they are back, the messages leave by themselves, in order |
| Commands were given up on | a dead-letter queue isn't empty | The log says why (`goes to notify.send.dead`). Fix the cause, then move the messages back with RabbitMQ's page (`http://localhost:15672`, "Move messages") |
| A service is behind with reading events | over 1000 events wait for it in Kafka, for 10 minutes | It may only be catching up after a stop. If the number grows, a listener fails on every try and says so in the log |
| The audit log was changed | the nightly check found an entry missing or changed | Don't repair it. Keep a copy of the database, and compare with the hashes in the log lines ([ADR 13](adr/0013-audit-chain.md)) |
| A payment needs a person | a payment ended as `FAILED` within the last day | The office finds it under Billing, Payments. [billing.md](billing.md) says what can have happened |
| A service waits for database connections | requests have been waiting for one for 3 minutes | A query is slow or a transaction stays open. The traces show which |

Four of them need numbers that only our services know, so those are metrics of our own: `healthpack.outbox.age`, `healthpack.dead.letters`, `healthpack.audit.broken` and `healthpack.payments.failed`.
