# End-to-end tests

Every service has its own tests, and in those the other services are stand-ins. These tests have no stand-ins: a real browser uses the whole system, as people do. They find what falls between the parts, such as an address that Caddy doesn't pass on, or an empty field that a page can't read.

```bash
scripts/images.sh        # the images of the code as it is now
scripts/e2e.sh           # starts everything, runs the flows, removes everything
```

It needs 10 GB of free memory and about ten minutes. Most of that is starting: once at the beginning, and once more when the demo starts over. CI does the same for every pull request, and publishes the images from `main` only after it.

## The flows

| | What somebody sees at the end |
|---|---|
| 1 Booking | A patient books a time, and a second one can't take it any more. The practitioner confirms it, and the patient has an email and a signed PDF |
| 1 Booking in Arabic | Another patient does the same from right to left, and the practitioner reads it in English |
| 2 A visit | It starts from the appointment, with a measurement and a diagnosis. The patient reads both in their record |
| 3 A dangerous lab value | A laboratory reports it from outside. The practitioner gets an alert on the page they have open, and the patient's open record shows the value without being loaded again |
| 4 A prescription | A drug that must not be taken with another one is stopped. With a reason it goes through, and two clicks at the pharmacy hand it out once |
| 5 The record | Everything of one patient on one page, the same for the practitioner and the patient. Another patient is told that there is no such record. An administrator finds every step in the audit log, and the log is complete |
| 6 Chat | A patient and a practitioner write to each other live |
| 6 The assistant | It answers only while the patient allows it. This setup has no keys for it, so then it says that it isn't available |
| 7 A death, a closed record | The coming appointments are cancelled, and no visit can be started, not even by typing its address |
| 8 The demo | The public logins of [free-server.md](free-server.md) are shown to visitors and have something to look at, and a visitor can't change their password. Whoever chose no language reads Arabic, on the login page too |

## How it works

1. `scripts/production.sh try keep demo` starts the same files as on a real server, with the images from `scripts/images.sh`, a mailbox and a storage. See [deployment.md](deployment.md).
2. The script makes users in Keycloak: administrators, a pharmacist, patients and practitioners. Everything else happens in the web app. The administrator of each flow registers the patient and the practitioner, and says which login is theirs.
3. Playwright runs in a container on the network of the setup, where `healthpack.test` leads to Caddy. The browser finds the two public addresses and the storage of the documents, and nothing else. So a page that needs an internal address fails here, as it would for a visitor.
4. The setup is a demo from the beginning, so the flows run next to its invented people. At the end the demo starts over, everything the flows made has to be gone, and flow 8 visits what is left.
5. The setup is removed, also after an error.

Three flows run at the same time. Each one has people of its own, so they don't meet, and all of them can run again in the same setup. Nothing is tried a second time: a flow that only works sometimes is a finding too.

Flow 2 books a time that begins in one or two minutes and waits for it, because a visit can't be started before its appointment. That is why it takes the longest.

## When a flow fails

The line says which step it was and what was missing. `.factory/e2e/failed/` has a picture of every open page, and a recording of all clicks, pages and requests:

```bash
cd e2e && npx playwright show-trace --host localhost ../.factory/e2e/failed/<flow>/trace.zip
```

Look at the pictures first, then at the log of a service: `docker logs healthpack-try-<service>-1`. For that the setup has to stay:

```bash
scripts/production.sh try keep demo        # once
scripts/e2e.sh --running                   # as often as you like, all flows
scripts/e2e.sh --running booking           # or one, by a part of its file name
docker compose -p healthpack-try down -v   # at the end
rm -r infra/production/generated/try      # its passwords and keys, or the secret scan finds them
```

## Writing one

- Do what a person does, and check what a person sees. No SQL, and no call to a service that a visitor couldn't make.
- Find things by role, label or text. If that is hard, a screen reader has the same problem, and the page should change.
- The browser of the tests has chosen English (`e2e/language.ts`), except where a flow says otherwise: `enter(login, 'ar')`. The words of the other languages are compared by the web app's own tests.
- Never wait for a number of seconds. Say what should appear, and Playwright waits for it. What is made in the background, such as a PDF, needs `reloadUntil`.
- `e2e/clinic.ts` has the steps that several flows share, `e2e/people.ts` the logins, and `e2e/outside.ts` the laboratory and the mailbox.
- All names, dates and values are invented.

## What isn't tested here

- Paying by card, and answers of the assistant: both need accounts at other companies.
- Text messages and messages on the device.
- Other browsers than Chromium, and small screens.
- What happens when a service is down. The tests of each service cover that, and [ADR 19](adr/0019-leave-a-failing-service-alone.md) says what should happen.
