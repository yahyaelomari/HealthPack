# 8. A message is saved with the change it belongs to, and sent afterwards

**Context.** Booking an appointment changes the database and has to tell notification-service. These are two systems, and no transaction covers both. Sending before the commit announces a booking that may still be rolled back. Sending after it loses the message if the service stops in between.

**Decision.** The message is a row in `outbox_message`, written in the same transaction as the change, so both are kept or neither is. A job reads the waiting rows every second, sends them, and deletes each one only when RabbitMQ has confirmed it. ShedLock makes sure that one copy of the service does this at a time, which also keeps the messages in order. The code is in `healthpack-common`; a service adds the two tables in its own migration and sets `healthpack.outbox.enabled=true`.

**Consequences.**
- When RabbitMQ is down, booking still works. The messages wait and go out later.
- A crash between the confirmation and the delete sends a message twice. Every receiver must recognise one it already handled.
- A message leaves up to a second late, and each service asks its database once a second.
- A message for a queue that doesn't exist stays in the table and is logged each time. A hundred of them would hold up the ones behind.
- Reading PostgreSQL's change log with Debezium would avoid the polling. It needs Kafka Connect and rights on the database's log, which is a lot for a few messages a second.
