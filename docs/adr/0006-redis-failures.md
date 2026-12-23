# 6. Without Redis the system gets slower, not wrong

**Context.** Redis holds three things: request counts for the gateway's rate limit, slot holds, and which patients exist. None of them is the only copy of anything.

**Decision.** When Redis doesn't answer within half a second, each use carries on without it. The rate limit lets requests through, booking skips the hold, and the patient check asks patient-service.

**Consequences.**
- Redis needs no backup and can be restarted at any time.
- While it is down there is no rate limit. For a clinic, refusing every request would be worse.
- Only "this patient exists" is cached, never "doesn't exist". Patients are deactivated and never deleted, so a yes stays true and the cache never has to be cleared.
