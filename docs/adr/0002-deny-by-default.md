# 2. An endpoint without a rule is closed

**Context.** The usual Spring setup ends with "any other request: logged in". A new endpoint whose rule is forgotten is then open to every patient with an account, and nobody notices.

**Decision.** Services build their security with `ServiceSecurity` from `healthpack-common`, which refuses every path that has no rule. There are four roles for people: PATIENT, PRACTITIONER, PHARMACIST and ADMIN. A pharmacist sees prescriptions and nothing else of the record. ADMIN runs the clinic and sees no clinical data.

**Consequences.**
- Forgetting a rule gives a 403 in the first test, not a leak.
- `AccessRulesTest` in each service lists every endpoint with who may call it. It is the quickest way to see the rules.
- Every new endpoint needs one more line of code.
