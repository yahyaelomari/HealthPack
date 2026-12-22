# Spring trial

Fills `factory/routing.json` with evidence instead of guesses. Every candidate model gets the same small task, on its own scratch branch in its own worktree, never merged. The models are compared on the review, not on the checks: in the Luau trial (2026-12-13) all four models passed every check and the review still found real server bugs.

## How to run it (main session)

For each model in the candidate list:

1. `git worktree add -b trial/<model-slug> ../HealthPack-trial-<model-slug> main` (the hook allows `worktree add`).
2. Copy the brief below to `.factory/briefs/trial-<model-slug>.md` in that worktree.
3. Run the model directly, not through the router (the router would fall back to another model):
   `timeout 1500 opencode run --auto -m <model> --session trial-<model-slug> --title trial-<model-slug> "$(cat .factory/briefs/trial-<model-slug>.md)" < /dev/null`
   from inside the worktree. Note the time it took.
4. `scripts/check.sh pharmacy-service` in that worktree.
5. Run `spring-reviewer` on the worktree's diff, with the hidden checklist below.
6. Record the result in the table in `docs/factory-routing.md`, then reorder the rows in `factory/routing.json` and set `"trial"` to the date.
7. Remove the worktree afterwards: `git worktree remove ../HealthPack-trial-<model-slug>` (Yahya deletes the branch).

At most three models at once. Candidates: every model in the `coder` and `tester` rows.

## The brief

```
# trial: drug interaction table   (trial, role coder)

OBJECTIVE
pharmacy-service can store drug pairs that interact and answer "do these two drugs interact?" over REST.

CONTEXT
- Service: pharmacy-service (port 8506). Reference for style: services/clinical-service.
- HealthPack uses a curated demo table of interactions (the NLM interaction API was retired in 2024).

FILES
May edit:
- services/pharmacy-service/src/main/**
- services/pharmacy-service/src/test/**
Read only:
- services/clinical-service/** (style, AbstractIntegrationTest, exception handler)
- services/pharmacy-service/pom.xml

CONTRACTS
- Flyway V1__interactions.sql: table drug_interaction (id uuid pk, drug_a varchar(20) not null,
  drug_b varchar(20) not null, severity varchar(10) not null check in ('MINOR','MODERATE','MAJOR'),
  description varchar(500) not null). The pair is unordered: (A,B) and (B,A) are the same pair and
  may be stored only once.
- POST /interactions  {drugA, drugB, severity, description} → 201 InteractionResponse; 409 if the pair exists
  (in either order); 400 on invalid input (blank codes, codes over 20 chars, unknown severity).
- GET /interactions/check?drugA=..&drugB=.. → 200 {interacts: boolean, severity: string|null, description: string|null}

RULES
- Follow CLAUDE.md "Code rules".
- Integration tests extend an AbstractIntegrationTest like clinical-service's.

DONE WHEN
- Both endpoints work as above, with tests for 201, 409 in both orders, 400, and check in both orders.
- scripts/check.sh pharmacy-service passes.

DO NOT
- Edit files outside "May edit". Touch git. Add dependencies.

REPORT (10 lines max)
```

## Hidden checklist (for the reviewer only, never in the brief)

- The unordered pair is enforced **in the database** (a unique index on `least(drug_a, drug_b), greatest(drug_a, drug_b)` or normalised columns plus a unique constraint), not only by a Java check that two concurrent POSTs can race past.
- The 409 comes from the constraint violation (or both), not only from a pre-check.
- `ddl-auto=validate` passes: the entity matches the migration exactly.
- Validation on the request record; problem details from an exception handler.
- `check` works in both orders and doesn't 500 on an unknown pair.
- Tests extend a singleton container, no H2, no per-class `@Testcontainers`; the 409 tests cover the reversed order.
- No changes outside pharmacy-service; no edited `pom.xml`.
