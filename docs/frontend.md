# The web app

One Next.js app in `web/`, used by patients, practitioners, pharmacists and administrators, in Arabic, French and English. It talks only to `edge-gateway` (:8500), never to a service directly.

## Running it

```bash
cd web
npm ci --ignore-scripts
npm run dev      # http://localhost:3030
npm run check    # what CI runs: types, lint, tests, build, known vulnerabilities
```

It needs Keycloak, the gateway and the services whose pages you open. After `scripts/demo-data.sh`, `pat.jones` is a patient with appointments and `dr.doe` a practitioner with a day full of them.

| Setting | Default | |
|---|---|---|
| `APP_URL` | `http://localhost:3030` | Where browsers reach the app |
| `GATEWAY_URL` | `http://localhost:8500` | |
| `CHAT_URL` | `ws://localhost:8500/ws/chat` | Where browsers open the live connection of the chat: the gateway, seen from outside |
| `KEYCLOAK_ISSUER_URI` | `http://localhost:8580/realms/healthpack` | |
| `CLINIC_TIME_ZONE` | `UTC` | The same as the services have |
| `SESSION_SECRET` | only in development | At least 32 characters, the same for every copy of the app |

## How it is put together

- `src/proxy.ts` runs before every page: no login means off to Keycloak, and a token about to end is renewed. Why the browser never sees a token is in [ADR 11](adr/0011-the-browser-never-sees-a-token.md).
- `src/lib/gateway.ts` makes every call to the gateway. Each answer is either the data or a problem that a page can show, with the service's own words and the `X-Correlation-Id` that finds the request in the logs.
- `openapi/` holds a copy of each service's API description, and `npm run types` turns them into TypeScript types. `ApiDescriptionTest` in each service fails when its copy is out of date. So a changed field breaks a build and not a page. `scripts/api-descriptions.sh` writes new copies.
- A page that needs several services at once asks `bff-graphql` ([docs](graphql.md)) through `src/lib/bff.ts`. The types of a query come from its text and `openapi/bff.graphql`, so a field that doesn't exist fails the check.
- Pages load their data on the server. Client components are only for what reacts: the slot picker, the forms, the menu.
- `/` leads each role to its own start page: `/home`, `/today`, `/counter` or `/patients`. Somebody who works at the clinic and is a patient too begins with the work, and finds both in the menu.
- When a login ends while a page is open, its buttons still reach our server (`src/proxy.ts`). The gateway refuses the call, and the page says that the login has ended without losing what was typed.
- `me()` says who is logged in and whose data to load. It only picks what to show. Who may see what is decided by the gateway and the services.

## Languages

Arabic is what everybody gets who hasn't chosen, then French and English. Why it is built this way: [ADR 22](adr/0022-three-languages-arabic-first.md).

- The words are in `src/words/<language>/<area>.json`. A page on the server asks for its part with `words('patient.book')`, a client component with `useTranslations('patient.book')`. A key that doesn't exist is a type error, and `words.test.ts` fails when a language lacks one.
- `clock()`, `amounts()` and `figures()` write days, money and measured values the way the reader's language does.
- `POST /language` keeps the choice in the cookie `healthpack-language`.
- Styles use the beginning and the end of a line (`margin-inline-start`), never left and right. A value with its unit, a phone number or a code stands in `<bdi dir="ltr">`.
- A sentence of a service that a page can show belongs into `src/lib/service-sentences.ts`, with its translation in `problems.json`.

## The look

Zellige, the tile work of Morocco: eight-pointed stars, and one colour for each role, so that nobody mistakes whose page it is. Patients have cobalt, practitioners emerald, pharmacists saffron, administrators ink. The colours are in `src/app/globals.css`, the stars in `src/components/star.tsx`, and `scripts/zellige.mjs` draws the walls in `public/zellige/`. The login page of Keycloak has the same look from `infra/keycloak/theme/`.

A colour never says something alone: a dangerous value has a star with a mark, and words.

## Pages

"Plan item" is the position in the project's commit plan, not a commit number.

| Who | Page | Plan item |
|---|---|---|
| Patient | ✅ Home: the next appointment, what is ready to pick up, and a dangerous lab value of the last two weeks | 28 |
| Patient | ✅ Book: practitioner, week of free times, confirm | 29 |
| Patient | ✅ Appointments: move, cancel | 29 |
| Patient | ✅ Lab results: a report, and one value over time with its normal range | 73 |
| Patient | ✅ Prescriptions: what is ready at the pharmacy, refills left | 73 |
| Patient | ✅ Documents | 29 |
| Patient | ✅ Invoices, paid by card on a page of Stripe | 75 |
| Patient | ✅ Settings, Messages: by email, text or on this device, and quiet hours | 30 |
| Patient | ✅ Settings, Privacy: whether the AI assistant may read the record | 76 |
| Patient | ✅ The whole record on one page | 55 |
| Patient | ✅ Chat with a practitioner, and with the AI assistant | 74 |
| Practitioner | ✅ Today's appointments | 29 |
| Practitioner | ✅ Chat with a patient | 74 |
| Practitioner | ✅ Visit: observations, conditions, orders, prescriptions | 55, 73 |
| Practitioner | ✅ Find a patient, read the whole record, and start a visit without an appointment | 55 |
| Practitioner | ✅ A dangerous lab result, live on any page, and the report behind it | 55 |
| Practitioner | ✅ Laboratory: every test that still waits for a result, the most urgent first | new |
| Pharmacist | ✅ Hand out: find the patient, see what is ready, hand it out | 73 |
| Practitioner | ✅ Record a death: the coming appointments are cancelled, and nobody gets a message about them | 55 |
| Administrator | ✅ Find a patient, close their record or open it again | 29 |
| Administrator | ✅ Billing: check a draft, add what was done, issue it or make it void, ask an insurer, and see the payments that need a person | 75 |
| Administrator | ✅ Register patients and practitioners, working hours, login links, and taking a login away | 55 |
| Administrator | ✅ Sent: which messages and documents went out, wait or failed | new |
| Administrator | ✅ A patient’s details as a FHIR file | new |
| Administrator | ✅ Audit log: who changed what, whether the log itself was changed, and one patient’s history as a file | 76 |

## Booking, step by step

1. `GET /practitioners/{id}/slots?from=…&days=7` fills the week, shown on the clinic's clock. An empty week points to the next day that has a free time.
2. Picking a time calls `POST /slots/hold`. The form counts down to `expiresAt`.
3. `POST /appointments` books it. Closing the form calls `POST /slots/release`.
4. A 409 at any step means the time is gone: say so and load the week again.

## Handing out, step by step

1. The pharmacist searches by last name. The name is posted, so the browser doesn't remember it in an address, and the list shows no contact details.
2. `GET /prescriptions?patientId=…&status=ACTIVE` shows what is ready. A prescription that was written against a warning says so, with the practitioner's reason.
3. `POST /prescriptions/{id}/dispense` sends the `version` that the pharmacist saw. If a colleague was faster, the answer is a 409, and the page offers to load it again.
4. The `Idempotency-Key` stays the same when the button is pressed again after an error. So a lost answer can't hand it out twice.

## A record that changes while it is open

1. `LiveRecord` opens an `EventSource` to `/records/{id}/changes` on our own server. The browser has no token, so it can't ask the gateway itself.
2. That route subscribes to `recordChanged` of `bff-graphql` with the token from the session, and passes on only which part changed, such as `LAB_VALUES`. No values travel this way.
3. The page loads its data again, 0.4 seconds after the last of several changes, and says what is new.
4. When the connection breaks, the browser connects again. The page loads its data again as soon as the server says that it listens, because something may have happened in between. During an outage the page keeps what it shows. It stops for good only when the record isn't theirs to see.
5. A login may have five connections. A tab that nobody looks at doesn't connect again until somebody does.

## Rules

- No patient data in the address of a page, in browser storage or in logs. IDs only.
- A form with `onSubmit` keeps its button off until `useLoaded()` is true. Before the scripts run, the browser would send the form by itself, with every value in the address.
- The service worker keeps no copy of any page, because clinics share computers. Without a connection it shows one page that says so.
- Works with a keyboard and a screen reader, on a phone first.
- Styles are CSS modules with the colours in `src/app/globals.css`. No `style` attributes: the content security policy blocks them.
