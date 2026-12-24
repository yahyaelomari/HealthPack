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
| `mrn` | yes | yes | no | yes |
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

## Limits

The caller decides how much work a request is, so there are limits:

| Limit | Setting | Default |
|---|---|---|
| Fields inside fields | `GRAPHQL_MAX_DEPTH` | 8 |
| Points for the whole query | `GRAPHQL_MAX_COMPLEXITY` | 50000 |
| Size of the request | `GRAPHQL_MAX_REQUEST_SIZE` | 20 KB, otherwise a 413 |

A field costs one point, and what is inside a list counts for each element: as many as there are IDs for `patients`, and 20 for the other lists. Each field at the top costs 1000 more, because it makes calls of its own. Fifty patients with everything cost about 43000 points.

## Try it

Start identity, patient, scheduling, clinical, lab, pharmacy and terminology-service, run `scripts/demo-data.sh` once, and start the BFF with `GRAPHIQL_ENABLED=true`. Then open `http://localhost:8509/graphiql`, add the header `Authorization: Bearer <token>`, and ask:

```graphql
query($id: ID!) {
  patient(id: $id) {
    firstName lastName mrn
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

Live values over GraphQL subscriptions don't exist yet.
