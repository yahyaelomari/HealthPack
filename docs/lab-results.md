# Results from a laboratory

A practitioner orders a test, the laboratory measures it, and the result ends up in the patient's record. Laboratories speak HL7 v2, a text format from the 1980s that nearly every hospital still uses.

```mermaid
sequenceDiagram
    actor DR as Practitioner
    participant LAB as lab-service
    participant LIS as Laboratory computer
    actor PAT as Patient
    DR->>LAB: POST /api/v1/lab-orders
    LIS->>LAB: GET /api/v1/lab-orders/waiting
    LAB-->>LIS: STAT first, then urgent, then routine
    LIS->>LAB: POST /api/v1/lab-results/hl7 (ORU^R01)
    LAB-->>LIS: ACK, in the record or not
    PAT->>LAB: GET /api/v1/lab-orders/{id}/results
```

## A message

```
MSH|^~\&|LIS|CITYLAB|LAB-SERVICE|HEALTHPACK|20260112101500+0100||ORU^R01^ORU_R01|MSG-1|P|2.5.1
PID|1||bbbbbbbb-0000-4000-8000-000000000001^^^HEALTHPACK||Jones^Pat
OBR|1|12121212-0000-4000-8000-000000000001|A-4711|24321-2^Basic metabolic 2000 panel^LN|||20260112093000+0100|||||||||||||||20260112101500+0100|||F
OBX|1|NM|2823-3^Potassium^LN||4.1|mmol/L|3.5-5.1|N|||F|||20260112095000+0100
OBX|2|NM|2345-7^Glucose^LN||104|mg/dL|<100|H|||F
```

Each line is a segment, and its fields are numbered from 1 behind the name. In `MSH` the first `|` counts as a field too.

| Field | What HealthPack does with it |
|---|---|
| `MSH-3`, `MSH-4`, `MSH-10` | The program and the laboratory that sent the message, and the number they gave it. Together with the login they say which message it is, and the same message is saved once |
| `MSH-11` | Has to be `P`, or empty. A message for training (`T`) or for finding a mistake (`D`) is refused, because its values are invented |
| `PID-3` | The patient. If the order is for someone else, the message is refused: two tubes may be mixed up. IDs of other systems can follow, they are not read |
| `OBR-2` | The order, as given in the list of waiting orders. Each order can be in a message once |
| `OBR-25` | Has to be `F`, final. Preliminary results and corrections aren't supported yet |
| `OBX-11` | The same for one value: `F`, or empty, because `OBR-25` already speaks for the whole order |
| `OBX-2`, `OBX-5` | The value. Only a number (`NM`), so neither `<0.5` nor two values as in `4.1~6.9` |
| `OBX-3` | What was measured, a LOINC code that terminology-service knows |
| `OBX-6`, `OBX-7` | The unit, and what is normal: `3.5-5.1`, `<100` or `>=60`. Any other text counts as no range |
| `OBX-8` | What the laboratory thinks of the value, if it says so. One mark, not two as in `H~HH` |
| `OBX-14`, `OBR-7` | When it was measured, or else when the sample was taken. Without an offset, `CLINIC_TIME_ZONE` counts. More than 5 minutes ahead of our clock it is refused, because such a value would hide every newer one |

Results never change, and an order takes them only once. So whatever could give one of these fields another meaning refuses the whole message instead of being skipped: a second value in a field, or an `OBX` that isn't below its order, for example after an `SPM`. Comments (`NTE`) are not read.

The patient's name and birth date in `PID` are never read, stored or logged.

## How a value is judged

| Flag | Means |
|---|---|
| `NORMAL` | Inside the reference range of the message. The limits themselves are inside |
| `LOW`, `HIGH` | Outside of it |
| `CRITICAL_LOW`, `CRITICAL_HIGH` | The patient is in danger now, for example with a potassium of 6.9 mmol/L |
| none | There is no range, and the laboratory says nothing |

Three sources are compared, and whoever sees the biggest problem wins: the reference range, the laboratory's own mark in `OBX-8` (`N`, `L`, `H`, `LL`, `HH`), and HealthPack's table `critical_limit`. Not every laboratory marks dangerous values, so the table is a second pair of eyes. It has 13 common limits for adults, **as a demo and not for the care of real patients**. A limit only counts for a value in the same unit.

## When a patient is in danger

A critical value causes the fact `lab-result.critical` on the Kafka topic `healthpack.lab-alerts`, a second or two after it was saved. It names the order, the patient, the practitioner and the visit, and not the test or the value.

notification-service reads it and writes to the practitioner who ordered the test, by email and, if that is set up, by text message. Quiet hours and switched off channels don't count here. The message names the order and not the patient, the test or the value. Several dangerous values of one order make one message. An alert older than a day is no longer sent. An administrator sets the address with `PUT /api/v1/practitioners/{id}/contact` in scheduling-service. Without one the message fails, and the service writes that to its log as an error.

Measured again within 15 minutes, the same test of the same patient causes no second alert. It does if another practitioner ordered it, if the value was too high and is now too low, and again after 15 minutes. `CRITICAL_VALUE_DEDUPE_WINDOW` changes the time. [ADR 14](adr/0014-critical-values-with-kafka-streams.md) explains how this works, and why an alert can arrive twice but never get lost.

## In the patient's timeline

The fact `lab-result.finalized` has IDs only. clinical-service reads it, asks lab-service over gRPC which test it was and how it went, and adds one line to the timeline. The values stay in lab-service, so there is one place that has them, and the line leads there with the ID of the order. While lab-service is down, Kafka brings the fact again. The line stays when the visit is cancelled later: the blood was measured, and nobody may overlook what was found in it.

## The answer

It is an HL7 message as well, and `MSA-1` says how it went.

| `MSA-1` | Means | What the laboratory does |
|---|---|---|
| `AA` | Everything is in the record | Nothing more |
| `AE` | Something in the message is wrong. Nothing was saved, and `ERR-8` says why | Correct it and send it again |
| `AR` | HealthPack doesn't take this kind of message | Report it another way |

An HTTP error means that the message wasn't judged at all: 400 for something that isn't HL7, 401 or 403 for a wrong login, 503 when terminology-service is down. After a 503 or a lost connection the laboratory sends the same message again. If it was saved the first time, it gets `AA` and nothing is saved twice.

A number that was used before gets `AA` only if every value in the message is in the record. Otherwise it is another message, for example because the laboratory's computer counts from 1 again after an update. It gets `AE`, nothing of it is saved, and the laboratory sends it again with a new number.

A message is saved as a whole or not at all, so a laboratory never has to find out which half arrived.

## Who may send

Only a login with the role `LAB`. The realm has one for development, the client `healthpack-laboratory`. It sees the orders that wait and can report results. It can't read results, not even its own.

## Try it

```bash
scripts/laboratory.sh                  # what waits
scripts/laboratory.sh <order-id>       # invented results for one order
scripts/laboratory.sh <order-id> high  # the same, with a dangerous potassium
```

Real laboratories usually open a TCP connection (MLLP) instead of using HTTP. A small adapter in the hospital, such as Mirth Connect, takes the message there and sends it on over HTTPS. The message stays the same.
