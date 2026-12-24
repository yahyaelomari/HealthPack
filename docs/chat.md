# Chat

A patient and a practitioner write to each other, and each sees at once what the other writes. A patient can also ask the AI assistant, in a room of its own. Whoever isn't connected gets an email, and finds everything in the history.

```mermaid
sequenceDiagram
    actor PAT as Patient's browser
    participant A as chat-service, copy A
    participant DB as PostgreSQL
    participant MQ as RabbitMQ
    participant B as chat-service, copy B
    actor DR as Practitioner's browser
    PAT->>A: POST /api/v1/chat/tickets
    A-->>PAT: a ticket for 30 seconds
    PAT->>A: WebSocket /ws/chat?ticket=...
    PAT->>A: SUBSCRIBE /topic/rooms.{roomId}
    DR->>B: the same, by chance on another copy
    PAT->>A: SEND /app/rooms.{roomId}.message
    A->>DB: save it, with the fact for Kafka
    A->>MQ: after the commit
    MQ-->>A: to everyone who listens
    MQ-->>B: to everyone who listens
    A-->>PAT: frame "message": it is saved
    B-->>DR: frame "message"
```

A message is saved first and shown after that. So nobody ever sees a message that isn't in the history, and a lost connection loses no message.

## Over REST

| `/api/v1/chat` | What it does |
|---|---|
| `POST /rooms` | Opens a room with `{"patientId"}`, `{"practitionerId"}` or `{"assistant": true}`. 201 for a new one, 200 if it was there |
| `GET /rooms` | My rooms, the last message first, with how much is unread and whether the other one is connected |
| `POST /rooms/{id}/close` | The practitioner ends the conversation. Opening the room again is theirs too |
| `GET /rooms/{id}/messages?before=&size=` | The history, the newest first. `before` is the ID of the oldest message the app has |
| `POST /rooms/{id}/messages` | Writes without a live connection: `{"body", "clientId"}` |
| `POST /rooms/{id}/read` | Everything up to `{"messageId"}` is read |
| `POST /tickets` | A ticket for one live connection. [ADR 15](adr/0015-chat-login-with-a-ticket.md) explains it |

Two people have one room, whoever opens it. A patient can write to a practitioner they have an appointment with, and a practitioner to every patient of the clinic. Somebody else's room is a 404, and an administrator sees none.

## Over the live connection

STOMP over a WebSocket at `/ws/chat?ticket=...`. An app may do this and nothing else:

| Frame | Destination | What it is for |
|---|---|---|
| `SUBSCRIBE` | `/topic/rooms.{roomId}` | Everything that happens in one of my rooms |
| `SUBSCRIBE` | `/user/queue/errors` | What went wrong with something I sent |
| `SUBSCRIBE` | `/user/queue/alerts` | Dangerous lab values of tests I ordered. Practitioners only |
| `SEND` | `/app/rooms.{roomId}.message` | `{"body", "clientId"}`, at most 4000 characters |
| `SEND` | `/app/rooms.{roomId}.typing` | No content |
| `SEND` | `/app/rooms.{roomId}.read` | `{"messageId"}` |

What arrives in a room has a `kind`:

| `kind` | Fields | Means |
|---|---|---|
| `message` | `message` | A new message, as in the history. Its sender gets it too, and recognises it by the `clientId` |
| `read` | `side`, `messageId` | That side has read everything up to this message |
| `typing` | `side` | Somebody is typing right now |
| `presence` | `side`, `online` | Somebody came or left |
| `answer` | `messageId`, `part`, `text` | The next piece of the assistant's answer to that question. `part` counts from 0 |
| `answer-failed` | `messageId`, `reason` | There will be no answer: `consent-needed`, `limit-reached` or `unavailable` |

An error has the `status` and the `detail` that the REST API would give, and the `clientId` if it was about a message. It doesn't end the connection. A frame over 16 KB does.

A connection has at most 20 subscriptions, each with an `id` of its own. One more gets the error 429, and `UNSUBSCRIBE` makes room again. Each subscription is a queue in RabbitMQ, which also carries the notices and the PDF jobs.

What an app has to take care of:
- **Subscribe first, then load the history.** The other way round, a message in between is missed.
- **The same `clientId` when it sends a message again.** Then the message is there once, however often it was sent.
- **A heartbeat every 10 seconds.** After 30 seconds without a sign of life somebody counts as away.
- **A new ticket after half an hour.** The connection then ends with the code 4000, and the app connects again.
- **Not again by itself after the code 4001.** A login may have ten connections to one copy of the service, and one more ends the oldest with this code. If that one came back by itself, it would end the next one, and the tabs would push each other out for ever. So it waits until somebody looks at that tab again.
- **The text is plain text**, and must never be shown as HTML.

## Whoever isn't connected

If the reader has no open connection, notification-service writes to them that a message waits, and not what it says. That doesn't happen once per message: each room gives at most one notice for every 24 hours, counted from the first message they haven't read, and only when a new message comes. So a notice that got lost doesn't silence the room for ever. A notice that couldn't be sent within a day is dropped.

When a phone loses its network without a goodbye, its owner counts as connected for up to 30 more seconds. A message in this time causes no notice. The next one does.

## The assistant

A question goes to ai-service, and the answer grows on the screen while it is written. Only a complete answer is saved, together with the documents it rests on. If it breaks off, the question stays and the answer is gone, because half an answer about someone's health can say the opposite of the whole.

One question at a time: another one gets a 409 until the answer is there. The room remembers until when it waits, so a server that crashes in the middle blocks it for two and a half minutes at most.

A patient who takes back their consent gets no more answers, and ai-service erases what it had read. The conversation stays, like any other: it is the patient's own, nobody else can open it, and the assistant sees none of it without consent.

## When something is down

| Down | What still works |
|---|---|
| Redis | Everything on open connections and over REST. Nobody can open a new connection (503), nobody knows who is connected, everybody gets a notice, and the limit of 30 messages a minute doesn't count |
| RabbitMQ | Writing and reading over REST. Live connections end, and the notices wait in the outbox |
| Kafka | Everything. The facts wait in the outbox, and the live lab alerts come later |
| scheduling-service, patient-service | Everything but opening a new room |
| identity-service | Open live connections. Every REST request is a 503 |
| ai-service | Everything but the assistant |

Kafka gets the facts `chat-room.opened`, `chat-message.sent` and `chat-room.closed`, with IDs and never with the text.

## Try it

Start identity, patient, scheduling and chat-service, and run `scripts/demo-data.sh` once. Then, in `http://localhost:8513/swagger-ui.html`:

1. Log in as `pat.jones` and open a room with the ID of a practitioner they have an appointment with.
2. Write a message. In another window, log in as `dr.doe` and find it under `GET /rooms`, as unread.
3. For the live part, use the chat in the web app in two browsers.

| Setting | Default |
|---|---|
| `CHAT_ALLOWED_ORIGINS` | `http://localhost:3030`, where the web app runs. Several with commas |
| `CHAT_MESSAGES_PER_MINUTE` | `30` for each login |
| `CHAT_CONNECTIONS_PER_LOGIN` | `10` for each login on one copy of the service. A practitioner needs two for a tab with a chat |
| `RABBITMQ_STOMP_PORT` | `61613`. RabbitMQ needs the plugin `rabbitmq_stomp` |
