# 3. identity-service knows whose record a login is

**Context.** A patient may open only their own record. The login token says who the user is in Keycloak, not which patient that is.

**Decision.** identity-service stores the link from a login to a patient or practitioner. A service asks it over gRPC on each patient request. Asking for another patient's list is a 403. Opening a single record that belongs to someone else is a 404, because a 403 would confirm that it exists.

**Consequences.**
- A removed link works at once. The answer is not cached, on purpose.
- When identity-service is down, patients get a 503. Staff are not affected, because their access depends on their role.
- Someone who works here can be a patient too, with the same login. So each endpoint names the roles that open every record there. A pharmacist who is a patient reads their own visits and nobody else's.
- One extra call per patient request, a few milliseconds.

**Not chosen.** The patient ID inside the token: no extra call, but a wrong link would stay valid until the token expires, and Keycloak would have to hold medical record links.
