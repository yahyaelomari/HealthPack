# 15. A ticket opens the chat, not a token

**Context.** The chat needs a WebSocket straight to the backend, and a browser can't add a header to one. The usual way out is the access token in the address, but addresses end up in logs, and [the browser has no token anyway](0011-the-browser-never-sees-a-token.md). A cookie would be sent along by itself, also when another website opens the connection.

**Decision.** The web app's server asks for a ticket with the user's token, and the browser opens the connection with the ticket.
- A ticket is 256 random bits, good for one connection within 30 seconds. Redis reads and deletes it in one step, so of two who try at the same moment only one gets in.
- Redis holds only its SHA-256 hash, with the login and the records it stands for. Whoever can read Redis can't connect with what they find.
- The service also compares the `Origin` that every browser sends with the address of the web app.
- A connection has no token that runs out. So it ends after 30 minutes, and the app needs a new ticket for the next one. Somebody who lost their access is out after that time at the latest.
- A login has at most ten connections to one copy of the service, and a connection at most 20 subscriptions. A ticket is free, but what it opens costs RabbitMQ memory that everybody shares.
- What a connection may do is a short list, and everything else is refused, above all sending to a room's topic past the service. Whether somebody belongs to a room is looked up each time they subscribe or write.

**Consequences.**
- A ticket in a log is worthless: it was used, or it is too old.
- Without Redis nobody can open a connection. That differs from [ADR 6](0006-redis-failures.md), because letting everyone in is no way to carry on. Open connections stay, and so does the chat over REST.
- The gateway lets `/ws/chat` through without a token. chat-service is the one that checks.
- Spring Security has a switch for WebSockets that asks for a CSRF token. It isn't used: a ticket can only be had with a token, so another website can't get one, and that is what the CSRF token is for.
- Taking away a role doesn't end an open connection. If 30 minutes are too long one day, a fact about it could close the connections at once.
