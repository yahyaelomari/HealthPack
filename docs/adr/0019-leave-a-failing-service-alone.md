# 19. A service that doesn't answer is left alone for a moment

**Context.** Most requests ask another service something. Each of those calls has a deadline of one or two seconds. When a service hangs, every request to it still waits that long, also the hundredth in a row. The waiting requests pile up in the services that call it, and the one that hangs gets no pause to recover.

**Decision.** Every gRPC call goes through a circuit breaker, one for each service that is called. When at least half of the latest 20 calls failed (and there were at least 10), the breaker opens: for ten seconds that service isn't asked, and the caller gets `UNAVAILABLE` at once. Then three calls find out whether it is back. If they haven't within two minutes, it is asked no longer and the ten seconds begin again. The breaker is an interceptor in `healthpack-common`, so no service has code for it, and a caller treats an open breaker like any other outage.

The gateway has the same for each route, and a time limit for the first byte of an answer. A browser gets a 503 or a 504 with a text that can be shown.

Spring Cloud's breaker brings a second guard along, a bulkhead that lets only 25 calls through at once. It is switched off. The 26th call failed although the service was fine, and those failures opened the breaker for everybody. A [load test](../load-tests.md) found it.

**What counts as a failure.** Only an outage: `UNAVAILABLE`, `DEADLINE_EXCEEDED`, no connection. A `NOT_FOUND` or a 503 that a service gave on purpose is an answer. An answer counts from its beginning, because one of the assistant's can take two minutes to end. A call that never left, for example because there was no token for it, says nothing about the other service and gives its place back.

**Consequences.**
- For up to ten seconds after a service is back, some requests still get "unavailable".
- Each copy of a service has breakers of its own. Three copies find out three times.
- Calls are not repeated automatically. A repeat makes an overloaded service worse, and most of our calls answer a person who can press the button again. Messages have their own repeats in RabbitMQ, Kafka and the outbox.
- The state of each breaker is the metric `resilience4j.circuitbreaker.state`.
