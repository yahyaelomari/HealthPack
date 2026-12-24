# 16. GraphQL for pages, and only in one place

**Context.** The page of a patient shows data from five services. Over REST that is five requests or more, and a day with 30 appointments asks patient-service for 30 names. Every page wants other fields, so one REST endpoint for each page would soon be many, and all of them would change with the pages.

**Decision.** `bff-graphql` answers GraphQL queries, and no other service does. BFF stands for "backend for frontend": it belongs to the web app, has no database, and gets everything from the other services over gRPC.
- **It only reads.** Whoever books an appointment or prescribes a drug calls the REST API of that service, which has the rules and the status codes for it.
- **Each field is loaded once for all patients of a query.** The lookups behind it take up to 100 IDs and run one SQL query, and tests count both: 50 patients cost one call for each kind of thing, and 100 patients cost as many SQL queries as one.
- **Access is decided here, for each field.** The other services see the token of the BFF and not the user's ([ADR 4](0004-service-tokens.md)), so they can't decide. The rules are one table in the code (`Part`), the answer is found when a record is opened, and it travels with the patient to every field.
- **A part that is missing doesn't take the rest away.** Every call has a deadline. A service that is down leaves its fields null, with an error that names them.
- **An open page hears that something changed, and not what.** A subscription names the part of the record, and the page asks for it again with a normal query. So the facts in Kafka stay free of patient data, and there is one place that decides who sees a value. It runs over server-sent events: the news goes one way only, and that needs nothing but HTTP.
- **A query has a price.** With REST the server decides how much work a request is. Here the caller does, so depth, points and size are limited before any other service is asked.

**Consequences.**
- The BFF can read everything about everyone. A mistake in its access rules shows more than a mistake in any single service would. That is why each cell of the table in [graphql.md](../graphql.md) has a test.
- The same rule now exists twice, once in the service's REST API and once here. When one changes, the other has to follow.
- GraphQL answers 200 even if something is missing, so an app has to look at `errors`. Null means "unknown" and an empty list means "none", and with prescriptions that is a real difference.
- Everything is a POST to one address. HTTP caches can't help, and a dashboard by URL shows one line. The spans of the gRPC calls show which service was slow.
- When one service is slow, the whole answer waits for it, at most until the deadline.
- For the live part every copy of the BFF reads every fact from Kafka. That is a few IDs for each thing that happens, so it stays small, but more copies don't make it less for each of them.
- News can be missed, for example while Kafka is down. That is why a page reads everything again after each new connection.

**Not chosen.**
- A WebSocket for the live part, as the chat has: it works in both directions, but the page has nothing to say, and it would need a login of its own ([ADR 15](0015-chat-login-with-a-ticket.md)).
- GraphQL in every service, joined by a gateway (federation): every team could extend the graph, but there is one team, and 13 more services would need these limits and rules.
- Passing the user's token on, so that every service decides by itself: safer against a mistake in the BFF, but the lookups would have to know the rules for people as well, and jobs without a user would need a second way in.
- The web app's server calling REST for each part: no new service, but one call per patient and per part. It did that until now.
