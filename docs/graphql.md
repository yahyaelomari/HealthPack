# GraphQL

A page about a patient needs their name, the next appointments, the timeline, lab values and prescriptions. These live in five services. `bff-graphql` answers all of it in one request, and only what the page asked for.

```mermaid
sequenceDiagram
    participant WEB as Web app
    participant BFF as bff-graphql
    participant ID as identity-service
    participant PAT as patient-service
    participant S as scheduling, clinical, lab, pharmacy
    WEB->>BFF: POST /graphql, with the user's token
    BFF->>BFF: is the query too big?
    BFF->>ID: for a patient: which record is their own?
    BFF->>PAT: BatchGetPatients, up to 50
    par at the same time, one call each
        BFF->>S: appointments, timeline, lab values, prescriptions
    end
    BFF->>S: the names of all practitioners in the page
    BFF-->>WEB: what was found, and which fields weren't
```

## What there is to ask

| Query | Answer |
|---|---|
| `patient(id)` | One patient |
| `patients(ids)` | Up to 50, in the order of the IDs. In the place of each unknown one there is a null, and an error |
| `me` | The patient and the practitioner that the login stands for |
| `concepts(category, text)` | Up to 20 codes for a search field. For a lab test ask twice in one query, for `PANEL` and for `MEASUREMENT` |

Every field is described in [`schema.graphqls`](../services/bff-graphql/src/main/resources/graphql/schema.graphqls). The web app has a copy in `web/openapi/bff.graphql`. After a change, `scripts/api-descriptions.sh bff-graphql` writes a new one, and a test fails until that is done.

## One call for fifty patients

GraphQL loads each field by itself, so a list of 50 patients with their lab values would be 50 calls to lab-service. Here the patients of a query are collected first, and then lab-service is asked once for all of them (`@BatchMapping`). It answers with one SQL query.

The names of practitioners come last, because only the appointments, the timeline and the prescriptions say whose are needed. They share one loader, so all names together are one more call to scheduling-service.

## Who sees what

| | Practitioner | Administrator | Pharmacist | Patient, own record |
|---|---|---|---|---|
| Name | yes | yes | yes | yes |
| `closed`: nothing new may be recorded | yes | yes | yes | yes |
| `mrn`, `birthDate`, `deceasedOn` | yes | yes | no | yes |
| `upcomingAppointments` | yes | without `reason` | no | yes |
| `timeline`, `labValues` | yes | no | no | yes |
| `prescriptions` | yes | no | yes | yes |
| `concepts` | yes | no | no | no |

For a patient, somebody else's record is `NOT_FOUND`, just like one that doesn't exist. What a role includes is decided once, when the record is opened, and always before another service is asked for the data. If one patient in a list has a part that the caller may not see, that part is refused for the whole list.

## When a field is missing

The status is 200 and the field is null. `errors` has the `path` of the field, a `message` that can be shown, and a reason in `extensions.classification`:

| Reason | Means |
|---|---|
| `FORBIDDEN` | Not for this role |
| `NOT_FOUND` | No such patient, or not yours |
| `BAD_REQUEST` | An ID that is none, more than 50 patients, a text that is too short |
| `UNAVAILABLE` | Another service is down, or took longer than two seconds. The other fields are there. After many failures it is [left alone for ten seconds](adr/0019-leave-a-failing-service-alone.md) |
| `INTERNAL_ERROR` | A bug. The log has the details, under the correlation ID of the answer |

**An app has to look at `errors`.** A null in `prescriptions` means "nobody knows", and never "takes nothing". That would be an empty list.

`concepts` is never null in the schema. When it fails, the whole answer is null, so it belongs in a query of its own.

## A page that stays up to date

While a record is open, the page hears that something in it changed, and reads that part again:

```graphql
subscription($id: ID!) { recordChanged(patientId: $id) }
```

It is sent like a query, but with the header `Accept: text/event-stream`. The answer doesn't end. It is a stream of [server-sent events](https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events), and this is what arrives when a laboratory report comes in:

```
:

event:next
data:{"data":{"recordChanged":"LISTENING"}}

event:next
data:{"data":{"recordChanged":"LAB_VALUES"}}

event:next
data:{"data":{"recordChanged":"TIMELINE"}}

:

event:complete
data:

```

A line with nothing but a colon is a comment. The first one comes at once, so that every proxy on the way knows that the connection works, and then there is one every 15 seconds. It doesn't mean that the page may listen: that is checked afterwards.

The first value is always `LISTENING`. It says that the page is accepted, and that from now on it hears every change or the stream ends. What the page read before this may be old, so this is the moment to read it again. Somebody who may not listen gets only the error. So does a page whose record can't be opened at the moment, because identity-service or patient-service is down, and it should leave on the screen what is there. When another service is down, `LISTENING` arrives as usual and that part is missing in the new answer.

The news never contains a value. The page asks `patient(id)` again, and there are all the checks.

```mermaid
sequenceDiagram
    participant S as lab-service
    participant K as Kafka
    participant B1 as bff-graphql, copy 1
    participant B2 as bff-graphql, copy 2
    participant P as An open page
    P->>B2: subscription recordChanged, with the user's token
    B2->>B2: may they see this record?
    B2-->>P: LISTENING
    S->>K: lab-result.finalized
    K->>B1: every fact goes to every copy
    K->>B2: every fact goes to every copy
    B1->>B1: nobody here has this record open
    B2-->>P: LAB_VALUES
    P->>B1: patient(id) again, on any copy
```

| Fact | Part |
|---|---|
| `appointment.*` | `APPOINTMENTS` |
| `encounter.*`, `observation.recorded`, `condition.*` | `TIMELINE` |
| `lab-result.finalized` | `LAB_VALUES`, and two seconds later `TIMELINE`, because clinical-service hears of it at the same moment and has to write it down first |
| `prescription.*` | `PRESCRIPTIONS` |

**Who may listen:** any practitioner, and patients to their own record. Everybody else gets one `event:next` with `errors`, then `event:complete`. The reasons are the ones above. After `UNAVAILABLE` it makes sense to try again, after `FORBIDDEN`, `NOT_FOUND` and `BAD_REQUEST` it doesn't.

**When it ends:** with the token, after 30 minutes at the latest, when the service stops, and when the same login opens a sixth page (then the oldest one ends). Each time the last event is `event:complete`. A page then connects again, and reads everything again after the new `LISTENING`, because nobody knows what happened in between.

**Kafka:** normally the copies of a service share the facts, and each one is read by one copy. Here every copy reads all of them, because a page can be connected to any copy. It starts at the end and Kafka doesn't remember how far it got. Without Kafka the service works, only the pages stay as they are until somebody reloads them. When Kafka answers for the first time, or after a failure, all pages connect again.

**A slow page** holds up nobody. It has a thread of its own, and what it hasn't read yet waits once for each part. A browser that is gone is noticed at the next comment or the one after.

Two metrics show how it is doing: `healthpack.live.pages`, how many are connected, and `healthpack.live.partitions`, which is 0 when this copy hears nothing from Kafka.

## Limits

The caller decides how much work a request is, so there are limits:

| Limit | Setting | Default |
|---|---|---|
| Fields inside fields | `GRAPHQL_MAX_DEPTH` | 8 |
| Points for the whole query | `GRAPHQL_MAX_COMPLEXITY` | 50000 |
| Size of the request | `GRAPHQL_MAX_REQUEST_SIZE` | 20 KB, otherwise a 413 |

A field costs one point, and what is inside a list counts for each element: as many as there are IDs for `patients`, and 20 for the other lists. Each field at the top costs 1000 more, because it makes calls of its own. Fifty patients with everything cost about 44000 points.

## Try it

Start identity, patient, scheduling, clinical, lab, pharmacy and terminology-service, run `scripts/demo-data.sh` once, and start the BFF with `GRAPHIQL_ENABLED=true`. Then open `http://localhost:8509/graphiql`, add the header `Authorization: Bearer <token>`, and ask:

```graphql
query($id: ID!) {
  patient(id: $id) {
    firstName lastName mrn birthDate deceasedOn closed
    upcomingAppointments { startsAt reason practitioner { fullName } }
    labValues { display value unit flag }
    prescriptions { display dosage refillsLeft }
  }
}
```

Stop lab-service and ask again: `labValues` is null with a reason, and the rest is there.

| Setting | Default |
|---|---|
| `GRAPHIQL_ENABLED` | `false`. The page loads its code from the internet |
| `GRAPHQL_INTROSPECTION_ENABLED` | `true`. **`false` in production**, so that nobody can read out the schema |
| `<SERVICE>_GRPC_TARGET`, `<SERVICE>_GRPC_DEADLINE` | The port on localhost, and `2s` |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` |
| `LIVE_LONGEST`, `LIVE_PAGES_PER_LOGIN`, `LIVE_KEEP_ALIVE` | `30m`, `5`, `15s` |
| `LIVE_TIMELINE_DELAY` | `2s`, for a laboratory report |

To see a change arrive, leave this open and record something for the patient in the web app:

```bash
curl -N http://localhost:8509/graphql -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -H 'Accept: text/event-stream' \
  -d '{"query":"subscription { recordChanged(patientId: \"<patient id>\") }"}'
```
