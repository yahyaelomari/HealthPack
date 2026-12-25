# The preview: always online, without a back end

The whole system runs on [a computer that isn't always on](own-computer.md). The preview is the same web app on Vercel, and there it is always on. It needs no service and no database, because it answers its own requests with simulated data.

## What a visitor sees

1. The first page asks the real system whether it is on (`/health`, at most 2.5 seconds).
2. **It is on:** the visitor goes there and is told nothing.
3. **It is off:** a message says that this is only the front end with simulated data, and whom to ask for the real system. It is in Arabic at first, with the three languages at its top. After "I understand, open the preview" the visitor chooses to be the doctor, the patient, the pharmacist or the administrator.
4. Every page then has a "Preview" label. "Be somebody else" keeps what was done, so an appointment that the patient books is in the doctor's day. "Start over" forgets it.

Some things happen by themselves, as in the real system: the laboratory answers after half a minute, and its first potassium value is a dangerous one. In the chat a prepared answer comes after some seconds, and says that it is one.

## How it is built

- Every request of the web app leaves through `web/src/lib/gateway.ts`. In the preview it goes to `web/src/preview/` instead of the gateway. The pages don't know the difference.
- The rules of the services are there too: a time can be booked once, a finished visit is closed, a dangerous pair of drugs is stopped, an invoice is paid once. They are written a second time and much shorter, so they are an imitation, not a proof that the services work.
- The answers have the types of `web/openapi/`. When an API changes, the preview no longer compiles until it follows.
- **What a visitor does stays in their own browser**, as a list of actions in an encrypted cookie. For each request the app begins with the same invented people and plays the list again. After a day, or when the cookie is full, it starts over. Why: [ADR 21](adr/0021-the-preview-keeps-nothing.md).
- Its people write in the language of the reader: the sentences are in `web/src/preview/written.ts`. What a visitor types stays as it is, unless it is one of these sentences to the letter.
- A document is a PDF without a signature, and says that it is a preview. The payment page asks for no card.

## Settings

| Variable | |
|---|---|
| `PREVIEW` | `true` turns it on. Never set it for a real clinic: there is no login |
| `APP_URL` | The address of the preview |
| `SESSION_SECRET` | At least 32 random characters |
| `REAL_SITE_URL` | Where the real system is, when it is on. Without it nobody is sent anywhere |
| `CONTACT_URL`, `CONTACT_PHONES` | Whom to ask for the real system. Several numbers are separated by commas. They belong in Vercel's settings, not in this repository |
| `CLINIC_TIME_ZONE` | Such as `Europe/Paris` |

On your own computer:

```bash
cd web && PREVIEW=true npm run dev
```

## Tests

`npm --prefix web run check` tests the rules. `scripts/preview-test.sh` then opens the built app in a real browser: the message at the start, a payment and its receipt, a dangerous lab value that arrives by itself, and the chat. CI does both.

## Publishing it

By hand, from `main`, with the [Vercel command line](https://vercel.com/docs/cli):

```bash
cd web && npx vercel deploy --prod
```
