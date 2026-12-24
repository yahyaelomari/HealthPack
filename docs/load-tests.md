# Load tests

They answer three questions that no other test here can: what a busy morning feels like, whether a second copy of a service really shares the work, and what people notice when one copy stops.

```bash
scripts/images.sh        # the images of the code as it is now
scripts/load.sh          # starts everything, measures, removes everything
```

It needs 12 GB of free memory and about twelve minutes. A bit more than three of them are measured, and the rest is starting and warming up. With less than 3 GB left it stops by itself and removes the setup.

> One computer runs the load, the whole system and its databases. So these numbers are good for comparing one run with another. They don't say how many people a real server can take.

## What is measured

| | | What must be true |
|---|---|---|
| 1 | A morning with one copy of each service: 50 patients look for a free time, hold it, and one in ten books it. 20 practitioners open their day, then a record, with the same question as the web app. Everybody clicks twice a second, which is far more than people do | |
| 2 | The same with two copies of the five services that carry it. They join while the load goes on, because that is when somebody adds a copy | |
| 3 | The race: 100 people hold the same time at the same moment, then 100 book the same time. Ten rounds each | One gets it, 99 get a 409, nobody gets an error |
| 4 | The same morning, and one of the two copies of scheduling-service is stopped in the middle | |
| 5 | What the bookings left behind | Each one is a fact in Kafka, once. No scheduled job ran on two copies at the same time. The audit log has all of them and is intact. No container was killed |

Speed never fails the script. The right column does.

## The numbers

From 2026-12-24, on a computer with 12 cores, which also ran the load. 135 requests a second, and the whole system used 2.6 to 3.9 of the cores. "After" is with the changes 1 to 5 below.

| | Requests | Median | 95 % | 99 % | Errors |
|---|---|---|---|---|---|
| One copy, before | 8096 in 60 s | 10 ms | 26 ms | 62 ms | 0 |
| Two copies, before | 8043 | 12 ms | 34 ms | 78 ms | 0 |
| One copy, after | 8055 | 11 ms | 30 ms | 82 ms | 0 |
| Two copies, after | 8109 | 11 ms | 24 ms | 38 ms | 0 |

One copy isn't busy at this pace, so a second one makes nothing faster. Only the slowest 1 % differs, and that proves little: the morning with one copy is always the first after the start, when Java is still warming up. What a second copy is for shows in the next table.

| | Before | After |
|---|---|---|
| The race, 100 people hold one time | 6 of 10 rounds had a winner. 614 of 1000 answers were errors | 10 of 10 rounds, 990 times 409, no error |
| The race, 100 people book one time | 6 of 10 rounds had a winner. 656 of 1000 answers were errors | 10 of 10 rounds, 990 times 409, no error |
| A copy of scheduling-service stops | 43 % of all requests failed until the end of the test. One gateway needed three minutes to recover | None of 5606 failed. In an earlier run 4 of 5598 did, all in the first tenth of a second |
| Bookings and facts in Kafka | 1286 and 1286 | 1510 and 1510 |
| Jobs that overlapped, facts published twice | 0 and 0 | 0 and 0 |

Nobody was ever booked twice, before or after: `no_double_booking` in the database decides that, however many copies ask. And the jobs were right from the start. In the last run copy 1 published facts 187 times and copy 2 232 times, taking turns through ShedLock.

The 43 % are from a run of their own. In the full run before the changes, scheduling-service had just been killed for its memory (number 4 below), so its numbers for the stop say nothing.

### Busier

The same people, but they wait only 50 to 150 ms between two clicks. Now the computer is full.

| | Requests a second | Median | 95 % | Errors | Cores in use |
|---|---|---|---|---|---|
| One copy, first run | 320 | 96 ms | 281 ms | 0 | 10.4 of 12 |
| Two copies, first run | 335 | 87 ms | 246 ms | 0 | 9.3 |
| One copy, second run | 458 | 38 ms | 135 ms | 0 | 8.9 |
| Two copies, second run | 355 | 79 ms | 217 ms | 0 | 9.1 |

So nobody gets an error, but these numbers can't say whether two copies take more than one. The two runs disagree. All copies share the same 12 cores with the databases and with JMeter. Perhaps it also matters that in the second run most first copies had been working for ten minutes, while the second ones had just started. The question needs a second computer.

## What it found

**1. The gateway let only 25 requests through to one service at once.** Spring Cloud's circuit breaker brings a second guard along, a bulkhead with room for 25 calls, and nobody had asked for it. The 26th got a 500. The breaker counted those as failures of the service and closed the door for ten seconds, for everybody. So a hundred people at 9:00 could take the booking away from the whole clinic, while scheduling-service was fine. It is switched off: the rate limit and the time limits do that job.

**2. Each gateway sent everything to one copy.** It asked for the address of a name once, took the first of the two, and kept it as long as Docker's name server allows: ten minutes. When both gateways picked the same copy, the other one got 6 of 5191 requests. When that copy stopped, its gateway kept asking it. Now the gateway takes turns between all addresses and asks again after five seconds. It takes turns with connections, not with requests: where it needs only a few, the shares can be uneven. One copy of bff-graphql got 18 % in one run and 48 % in another.

**3. A copy that joined later got no gRPC calls from those who were there before.** We expected that one connection would carry everything (`pick_first`). That isn't so: Spring Boot sets `round_robin` for every channel, and `static://` asks the name server too. But a channel only looks again when a connection ends, and under load none does. The new copy of identity-service got 0 of 579 calls. Now a server ends each connection after a minute, and the caller then finds everybody. A call that is still running may finish: it gets 30 seconds more, which is far longer than our time limits. Only ai-service needs more, because writing an answer can take almost two minutes. It gives three.

**4. A service was killed for its memory, seconds after the race.** Java was allowed 70 % of the container's 640 MB for its heap. Beside the heap it needs about 200 MB for classes and code and 130 MB for everything else, which together is more than there is. Linux then kills the process, Docker starts it again, and half a minute later it looks as if nothing had happened. The script now says so. With 45 % scheduling-service still reached 628 of 640 MB on a busy morning. Now a container has 768 MB and the heap gets 40 % of it, which is 300 MB. The same service then used 660 MB. Under this load the services have 50 to 120 MB in their heap.

**5. Two copies of everything could run out of database connections.** See below.

The lesson of the first three: a second container isn't a second copy until something sends it work, and only a measurement shows that.

## How it works

1. `scripts/production.sh try keep` starts the same files as on a real server. Seven services that this load never asks are stopped again, to make room for the second copies.
2. `quality/load/data/` puts in 5000 invented patients with visits, lab values and prescriptions, 20 practitioners and 108,000 appointments. An empty database is always fast.
3. Keycloak gets 121 logins and a client that gives a token for a password, with one import. The real web client doesn't do that, and this one is gone with the setup. Each person has a login of their own, because the gateway limits each to 20 requests a second.
4. JMeter runs in a container on the inner network and talks to the gateway. Caddy, the web app and the login pages aren't measured. Half of the people use the first copy of the gateway and half the second.
5. Who answered comes from the metrics of each copy (`http.server.requests` and `grpc.server`). Who ran a job comes from a trigger on the table `shedlock`, which this test adds and which writes down every lock.

The first seconds never count: each service is warmed up before, and JMeter's own first ten seconds are left out.

Everything that JMeter wrote is in `.factory/load/`, one line for each request, with IDs only. To look closer, keep the setup:

```bash
scripts/production.sh try keep                              # once
scripts/load.sh --running                                   # as often as you like, everything
scripts/load.sh --running two race                          # or some parts: one two race stop jobs
PAUSE_LEAST=50 PAUSE_MORE=100 scripts/load.sh --running one   # busier: milliseconds between two clicks
docker compose -p healthpack-try down -v                    # at the end
rm -r infra/production/generated/try                       # its passwords and keys, or the secret scan finds them
```

`LOAD_SETTINGS=<file>` puts one more Compose file on top. That is how a setting is tried before it goes into a service.

The plans are `quality/load/morning.jmx` and `race.jmx`. JMeter's window opens them, and the tables come from `quality/load/report.py`.

## Database connections

Every copy of a service keeps 10 open.

| | Connections |
|---|---|
| Measured: all 13 services with a database once, and Keycloak | 134 |
| Measured in this test: 8 of them, three with a second copy, and Keycloak | 116 |
| Calculated: two copies of all 13 | 260 |
| Keycloak, if it is very busy | up to 100, its own default |
| What PostgreSQL allows here, without the 3 it keeps for its administrator | 297 |

260 and 100 don't fit. So Keycloak gets at most 20 (`KC_DB_POOL_MAX_SIZE`). A third copy of everything needs PgBouncer or smaller pools, not a higher limit: each connection is a process in PostgreSQL.

## What isn't measured

- How many people a real server can take, and how many more with two copies. That needs the server, and the load from another computer.
- The new memory and gRPC settings on the services that weren't doubled here, such as document-service.
- Caddy and the web app in front of the gateway, and how they share requests between two gateways.
- Two copies of the services that this load doesn't use, such as chat.
- PostgreSQL, Kafka, RabbitMQ and Redis run once. When one of them stops, everything that needs it waits.
