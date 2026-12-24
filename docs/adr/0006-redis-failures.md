# 6. Without Redis the system gets slower, not wrong

**Context.** Redis holds three things: request counts for the gateway's rate limit, slot holds, and which patients are active. None of them is the only copy of anything.

**Decision.** When Redis doesn't answer within half a second, each use carries on without it. The rate limit lets requests through, booking skips the hold, and the patient check asks patient-service.

**Consequences.**
- Redis needs no backup and can be restarted at any time.
- While it is down there is no rate limit. For a clinic, refusing every request would be worse.
- Only "this patient is active" is cached, never "doesn't exist" or "has left". A patient who is missing now can be registered a second later.
- That yes can stop being true. So scheduling-service and clinical-service forget it as soon as Kafka brings `patient.deactivated` or `patient.died`, and after ten minutes in any case. Without the first, somebody could still book for a patient whose appointments were cancelled because they died, and nothing would cancel that again.
