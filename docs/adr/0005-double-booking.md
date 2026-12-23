# 5. The database prevents double booking, Redis only makes it polite

**Context.** Two people can pick the same slot in the same second. Checking "is it free?" in Java and then saving loses that race, more so with several copies of the service.

**Decision.** A PostgreSQL exclusion constraint refuses two appointments of one practitioner that overlap. Separately, a picked slot is held in Redis for two minutes while the form is filled in, so the second person sees it is taken before typing everything.

**Consequences.**
- No bug in the application can create a double booking.
- When Redis is down, holds stop working and booking goes on. The loser of a race then gets a 409 at the end instead of at the start.
- A cancelled appointment is excluded from the constraint, so its slot is free again at once.

**Not chosen.** A lock in Redis as the only protection: a lock can expire while its owner is still working.
