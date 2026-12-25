# Decision records

One page per decision that would be expensive to change: what the problem was, what we chose, and what it costs.

| # | Decision |
|---|---|
| 1 | [gRPC between services, REST for everyone else](0001-grpc-between-services.md) |
| 2 | [An endpoint without a rule is closed](0002-deny-by-default.md) |
| 3 | [identity-service knows whose record a login is](0003-own-records-through-identity-service.md) |
| 4 | [Services show a token of their own](0004-service-tokens.md) |
| 5 | [The database prevents double booking, Redis only makes it polite](0005-double-booking.md) |
| 6 | [Without Redis the system gets slower, not wrong](0006-redis-failures.md) |
| 7 | [No patient data in logs, traces or error messages](0007-no-patient-data-in-telemetry.md) |
| 8 | [A message is saved with the change it belongs to, and sent afterwards](0008-transactional-outbox.md) |
| 9 | [A request to notify someone says who, never where](0009-notifications-name-the-patient.md) |
| 10 | [A document is made once, however often it is asked for](0010-documents-made-once.md) |
| 11 | [The browser never sees a token](0011-the-browser-never-sees-a-token.md) |
| 12 | [A fact is published once, for everyone, and kept](0012-facts-in-kafka.md) |
| 13 | [A changed audit log can be noticed, even by whoever runs the database](0013-audit-chain.md) |
| 14 | [An alert can arrive twice, but never not at all](0014-critical-values-with-kafka-streams.md) |
| 15 | [A ticket opens the chat, not a token](0015-chat-login-with-a-ticket.md) |
| 16 | [GraphQL for pages, and only in one place](0016-graphql-only-in-the-bff.md) |
| 17 | [The assistant reads documents only with consent, and never learns who the patient is](0017-ai-only-with-consent.md) |
| 18 | [A payment is saved step by step, and undone with a refund](0018-payment-saga.md) |
| 19 | [A service that doesn't answer is left alone for a moment](0019-leave-a-failing-service-alone.md) |
| 20 | [A service gets its secrets by proving who it is](0020-secrets-from-vault.md) |
| 21 | [The preview keeps what a visitor does in their own browser](0021-the-preview-keeps-nothing.md) |
| 22 | [Three languages, and Arabic when nobody chose](0022-three-languages-arabic-first.md) |
