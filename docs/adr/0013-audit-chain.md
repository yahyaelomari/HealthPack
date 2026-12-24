# 13. A changed audit log can be noticed, even by whoever runs the database

**Context.** An audit log answers "who changed this record?", sometimes years later and in a dispute. It is worth little if someone could have changed the log itself, and the people with the best access to a database are the ones who run it.

**Decision.** audit-service reads every topic whose name starts with `healthpack.` and adds each fact to one table.
- **A chain.** Each entry has a hash over its position, the time, the fact exactly as it was read, and the hash of the entry before it. A changed, removed or inserted entry makes every hash after it wrong.
- **With a key.** The hash is an HMAC-SHA256, and the key is not in the database. With a plain SHA-256, someone could change an entry and calculate all later hashes again.
- **One row for the end of the chain.** Whoever adds an entry locks it first, so several copies of the service build one chain without gaps.
- **Once.** Kafka can deliver a fact twice. The fact's ID is unique in the table.
- **The database refuses** to change, delete or empty the table. This stops mistakes. The chain is there for the people who can switch that off.
- **Nothing is skipped.** While the database is down, the service tries again until it works. A message that is no fact goes to a table of its own, and the next one is read.

**Consequences.**
- Entries are added one at a time, a few hundred a second. That is far more than a clinic makes.
- Without the key, the log can't be verified any more. It has to be kept as long as the log, and separately from it.
- Someone who removes the newest entries and corrects the end of the chain leaves a chain that is right, but too short. Every verification logs the position and hash of the last entry, and the logs are kept in another system. The facts are also still in Kafka.
- The log shows who changed something, not who looked at it. For that the services would have to publish reads too.
