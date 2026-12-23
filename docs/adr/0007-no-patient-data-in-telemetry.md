# 7. No patient data in logs, traces or error messages

**Context.** Logs and traces are read by people who may not read patient records, and they are kept elsewhere with other rules. Patient data gets into them by accident: we found the names from a patient search in the gateway's traces, because Spring records whole URLs.

**Decision.** Logs carry IDs only. `healthpack-common` cuts the query part from every URL before a trace is stored. PostgreSQL's error details, which quote the failing row, are switched off. An unexpected error tells the caller only that something went wrong.

**Consequences.**
- Every answer has an `X-Correlation-Id` header. It finds the log lines and the trace of that request, so support needs no personal data to start from.
- Some errors are harder to read. The constraint's name still says which rule was broken.
- A new kind of telemetry has to be checked for the same problem.
