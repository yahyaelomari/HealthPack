# Frontend plan

One Next.js app in `web/`, used by patients, practitioners and admins. It talks only to `edge-gateway` (:8500), never to a service directly.

## Login

- Keycloak's `healthpack-web` client, authorization code flow with PKCE.
- The Next.js server keeps the tokens in an encrypted, http-only cookie and adds the bearer token when it calls the gateway. Browser code never sees a token, so a script injected into a page can't steal one. It also means the gateway needs no CORS rules.
- After login the app calls `GET /api/v1/identity/me`. Its roles pick the home page, and `patientId` or `practitionerId` says whose data to load. A patient login that isn't linked yet gets a page that says so, not an empty dashboard.
- The app runs on port 3030: Grafana has 3000. The realm's redirect addresses change with it.

## Pages

"Plan item" is the position in the project's commit plan, not a commit number.

| Who | Page | Needs | Plan item |
|---|---|---|---|
| Patient | Home: next appointment, last visits | appointments, encounters | 29, 55 |
| Patient | Book: practitioner → week of free slots → confirm | practitioners, slots, hold, appointments | 29 |
| Patient | My appointments: move, cancel | appointments | 29 |
| Patient | My record: details, visits, lab results, prescriptions | patients, encounters, lab, pharmacy | 55, 73 |
| Patient | Chat and AI assistant, invoices, consent | chat, ai, billing, identity | 74 to 76 |
| Practitioner | Today: appointments, open a visit | practitioners/{id}/appointments, encounters | 29, 55 |
| Practitioner | Visit: observations, conditions, orders, prescriptions | clinical, lab, pharmacy | 73 |
| Admin | Patients, practitioners and their working hours, login links | patients, practitioners, identity | 29 |
| Admin | Audit search | audit | 76 |

## Booking, step by step

1. `GET /practitioners/{id}/slots?from=…&days=7` fills the week. Times come in UTC, and the answer names the clinic's time zone to show them in.
2. Picking a slot calls `POST /slots/hold`. The form counts down to `expiresAt`.
3. `POST /appointments` books it. Closing the form calls `POST /slots/release`.
4. A 409 at any step means the slot is gone: say so, reload the week, keep what was typed.

## Rules

- Every list is paged. A patient's appointments and visits come newest first, 20 at a time; a practitioner's day comes earliest first, 50 at a time. The answer is `{ content, page: { size, number, totalElements, totalPages } }`.
- Server components load data, and client components are only for what reacts: the slot picker, forms, chat.
- API types are generated from each service's OpenAPI document, so a changed field breaks the build and not the page.
- Every error shows the `detail` of the problem answer and its `X-Correlation-Id`, which finds the request in the logs.
- No patient data in URLs, browser storage or logs. IDs only.
- Works with a keyboard and a screen reader, on a phone first.
- Playwright covers each flow, logged in as the realm's demo users.
