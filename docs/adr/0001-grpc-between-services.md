# 1. gRPC between services, REST for everyone else

**Context.** Booking an appointment or opening a visit starts with the same question to patient-service: does this patient exist? These calls are small, frequent and internal. Browsers and other clients need something they can call without generated code.

**Decision.** External APIs are REST. Services call each other over gRPC, with contracts in `platform/healthpack-proto`. Every call has a deadline (2 seconds by default). "Not found" and "unavailable" become the caller's own exceptions, so a stopped patient-service is a 503 and never a hanging request.

**Consequences.**
- A changed contract breaks the build instead of a call at runtime.
- Lists use a batch call (`BatchGetPatients`, up to 100 IDs), so 50 patients cost one call and not 50.
- gRPC can't be tried with `curl`, and there are two ways of calling to learn.

**Not chosen.** REST everywhere: simpler, but every service would hand-write clients and parse JSON on its busiest calls. Events only: a booking needs the answer now.
