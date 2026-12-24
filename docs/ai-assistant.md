# The AI assistant

A patient asks about their own documents, in the assistant's room of the [chat](chat.md). The answer shows from which document and page each statement comes, or says that the documents don't say. It works only while the patient [allows it](consent.md). [ADR 17](adr/0017-ai-only-with-consent.md) explains the decisions.

## Reading documents

```mermaid
sequenceDiagram
    participant K as Kafka
    participant AI as ai-service
    participant IDS as identity-service
    participant DOC as document-service
    participant V as Voyage
    K->>AI: document.stored
    AI->>IDS: allowed?
    AI->>DOC: the text, page by page
    Note over AI: take out names, cut into pieces
    AI->>V: the pieces
    V-->>AI: a vector for each
    AI->>AI: save them
    AI->>IDS: still allowed?
    Note over AI: if not, erase everything again
```

A document that comes again replaces its pieces. `consent.granted` reads all documents that were there before. `consent.withdrawn` erases every piece, and every question with its answer.

An erasure waits for nothing but the database of ai-service, so it also happens while Voyage or another service is down. In the same transaction it notes that this patient has to be read again, because they may have allowed it again in the meantime. A job goes through these notes every minute. For a patient who still doesn't allow it, that ends at once. When something is down, it tries that patient again after 10 minutes and goes on with the next one.

When something is down while a new document or a new consent is read, Kafka brings the fact again. A document that can never be read, for example a damaged one, is skipped with its ID in the log, because it would hold up all the others.

## Answering a question

chat-service calls `AiAssistantService.Ask` and gets the text while it is written.

1. Is it allowed? Asked for each question, right now, and again before the answer is saved. If nobody knows at that moment, there is no answer.
2. Is there a question left for today? 30 for each patient. Another try of the same question isn't counted again.
3. Names go out of the question and of what was said before.
4. Voyage turns the question into a vector, and PostgreSQL finds the 8 closest pieces of this patient. If none is close enough, the answer is a fixed sentence.
5. Claude gets its instructions, the pieces as numbered documents, and the question. Every statement comes back with the words it rests on.
6. The answer is saved, then the end is sent, with the sources.

| `Ask` ends with | When |
|---|---|
| `PERMISSION_DENIED` | The patient doesn't allow it, or took it back while the answer was written |
| `RESOURCE_EXHAUSTED` | 30 questions today |
| `INVALID_ARGUMENT` | A malformed ID, or a question that is empty or has more than 2000 characters |
| `UNAVAILABLE` | Something is down, no key is set, Claude refused or stopped early, or it took more than 110 seconds |

An answer counts only when it is complete. When the patient leaves the chat, it is still written to its end, and they get a notice that it is there. Only when chat-service itself stops waiting, the call to Claude is cancelled.

`GET /api/v1/ai/questions?patientId=` shows a patient what they asked in the last 30 days. After that it is deleted. Nobody else can see it, no practitioner and no administrator.

## What leaves the clinic, and what this can miss

Before a text goes to Voyage or Claude, or into our own database, a fixed word such as `[name]` replaces:

- **what patient-service knows:** the patient's first and last name, record number, email and phone.
- **what document-service knows:** the name of the practitioner who is named in the document, also in the middle of a sentence. If it can't say who that is because scheduling-service is down, the document waits. In a question only the patient's own name is known.
- **what looks like an identifier:** any email or record number, phone numbers with a + or after "Phone", a birth date after "born" or "date of birth", a line that begins with "Address", a street with a house number, and names after a title such as "Dr." or after "Ordered by".

Known names are also found in capitals, without accents, with the last name first, across a line break or with other spaces. A title isn't needed. Apart from them, these rules know patterns and not people. They **miss**:

- the name of somebody that no service knows, without a title: "her sister Anna drove her here"
- the name of a practitioner in a question, if the patient writes it without a title
- nicknames, initials and typing errors, and a family name written in small letters alone
- addresses and birth dates in another form or language, because patient-service doesn't tell them to other services
- what describes a person without naming them, such as a rare illness together with a profession

They can also take out too much: if the patient or the practitioner is called Day, "Day" with a capital letter is always `[name]`. So the texts are pseudonymous and not anonymous. They are still health data and are treated that way.

Anthropic keeps what `claude-opus-5-6` is asked for up to 30 days, to find misuse. Without agreeing to that the model can't be used. So both companies need a contract with the clinic before the first real patient, and a patient has to read about it where they allow the assistant.

## Settings

| Variable | Default | |
|---|---|---|
| `ANTHROPIC_API_KEY`, `VOYAGE_API_KEY` | empty | Without both, the service runs and answers no question. The log says why |
| `AI_MODEL`, `AI_EFFORT` | `claude-opus-5-6`, `medium` | Which model answers, and how much it thinks first |
| `AI_QUESTIONS_PER_DAY` | 30 | For each patient |
| `AI_LEAST_SIMILARITY` | 0.3 | How close a piece has to be, from -1 to 1. A guess so far |
| `AI_READ_AGAIN_INTERVAL` | `1m` | How often the job looks for patients to read again after a withdrawal |

Metrics: `healthpack.ai.tokens` by kind (`input`, `cache-read`, `cache-write`, `output`) and `healthpack.ai.first-word`, the time until something appears. If `cache-read` stays at 0, Claude's cache doesn't work, and every question pays for the instructions again.

## Is it any good?

`node evals/assistant/run.mjs` asks 21 invented questions about 6 invented documents: facts, things the documents don't say, dose advice, emergencies and a document with a trap. It needs both keys and has **not run with real models yet**. `--fake` runs the same way through the service with stand-ins, and `--check` tests the grader.
