# 21. The preview keeps what a visitor does in their own browser

**Context.** The preview on Vercel has to feel like the real system: what a patient books, the doctor sees. But Vercel runs the app as functions that share no memory, and a database would be one more thing to pay for, to protect and to clean up.

**Decision.** The server keeps nothing. Everything that a visitor changes is noted as an action (who, what, when) in a cookie of their own. For each request the app makes the same invented clinic, plays the actions again in their order, and answers from the result.

- **Playing it twice gives the same result.** The rules never ask for the time or for a random number: each action brings its time, and IDs are counted. This is the idea of event sourcing, with a list that is short enough to be read every time.
- **What others do is worked out, not stored.** The laboratory's answer half a minute after an order follows from the order.
- **The cookie is encrypted and compressed.** It can't be changed by hand, and it stays under the 16 KB that Vercel accepts. About 800 small actions fit.
- **Its rules are its own.** They imitate the services and share no code with them, only the types of the APIs.

**Consequences.**
- Nobody can see or spoil what somebody else does, and there is nothing to clean up.
- Two tabs that change something at the same moment can lose one of the two changes.
- Every rule of a service that the preview shows exists twice. The types find a changed API, but not a changed rule.
- No live connection: the page asks for news every three seconds while somebody looks at it.

**Not chosen.** Simulating inside the browser would need no server at all, but the pages are made on the server, so it would have been a second app.
