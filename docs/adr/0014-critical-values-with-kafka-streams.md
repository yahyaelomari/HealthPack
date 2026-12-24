# 14. An alert can arrive twice, but never not at all

**Context.** A potassium of 6.9 can stop a heart, so the practitioner has to hear about it at once. Laboratories measure such a value again right away, to be sure. If every measurement caused an alert, people would start to ignore them.

**Decision.** lab-service decides whether a value is critical when it saves it. A small Kafka Streams program inside lab-service decides whether it is news.
- A critical value goes through the outbox into a topic of the service's own, `lab-service.critical-values`. It is saved in the same transaction as the result, so no crash comes between the two.
- **The key is the series:** the same test of the same patient, ordered by the same practitioner, again too high or again too low. When a second practitioner ordered it too, both hear of it. Kafka brings everything with the same key to the same copy of the service, so the copies need no lock.
- The program remembers when each series last had an alert. Another value within 15 minutes is dropped. The time is the one when the value was saved. After an outage, hours of values arrive in one second, and by their arrival most would look like repeats.
- What is left goes to `healthpack.lab-alerts` as the fact `lab-result.critical`. notification-service, the chat and the dashboard can each read it there.
- Like every fact ([ADR 12](0012-facts-in-kafka.md)) it has IDs only. Which test it was and how high the value is stay in lab-service, behind a login.

**No exactly-once.** After a crash, Kafka Streams reads its last messages again. Its memory may already say "there was an alert" while the alert itself never reached Kafka, and a simple filter would then drop it for good. So the memory holds the ID of the value that caused the alert, and the same value again is no repeat. The alert goes out a second time, with the same ID, and readers handle an ID only once anyway. Kafka's transactions would solve this too, but every reader would have to be set up for them, and one that isn't would not notice.

**Consequences.**
- A repeat could also be found with a query in PostgreSQL, and with one database that would be simpler. Kafka Streams keeps the rule apart from saving results, and a rule over several values, such as "rising for three days", fits in the same place.
- When Kafka is down, results are still saved, and the alerts wait. A laboratory phones in critical values anyway, and that has to stay so: this alert comes on top of the call.
- Kafka Streams stops for good when a topic is missing or Kafka stays away too long. `AlertStream` looks every 10 seconds and starts it again.
- When a copy of the service crashes, its share of the alerts waits for about 10 seconds, until Kafka gives the work to another copy. A copy that is stopped hands it over at once.
- A message that can't be read is logged and skipped, because one bad message must not silence all alerts after it.
- The number of partitions, 6, is also the largest number of copies that share the work.
