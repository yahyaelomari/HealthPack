# CLAUDE.md

@README.md

HealthPack is built by an agent factory: Claude orchestrates, plans and reviews; workers on free models (OmniRoute, FreeLLMAPI, OpenCode) write most of the code. Yahya approves specs, answers open questions and runs the services. He must be able to explain every part in an interview, so every milestone ends with an interview-coach session.

## Layout of one service

Follow `services/clinical-service`, the reference service:

```
com.yahyaelomari.healthpack.<service>/
  domain/        JPA entities (Lombok @Getter/@Builder, behaviour methods like finish()/cancel()), enums
  repository/    Spring Data interfaces
  service/       @Service @Transactional @RequiredArgsConstructor; reads are @Transactional(readOnly = true)
  api/           @RestController classes; api/dto/ holds Java records for requests and responses
  mapper/        MapStruct, @Mapper(componentModel = "spring")
  exception/     one exception per failure + a per-service @RestControllerAdvice (<Service>ExceptionHandler)
  grpc/          gRPC clients and servers
  config/        Spring configuration (OpenApiConfig, SecurityConfig)
  event/         Kafka event publishing and listening
src/main/resources/db/migration/   Flyway: V<n>__<what>.sql
src/test/java/.../support/AbstractIntegrationTest.java   the singleton Postgres container
```

The target design (entities, operations, events and six flows) is in `diagrams/design/`; its README lists where later decisions win. Read the relevant diagram before planning a service. Ports and responsibilities are in the README's service table. `platform/healthpack-proto` holds every `.proto`; `platform/healthpack-common` holds plumbing only.

## Code rules

**Data**
- Flyway owns every schema. Hibernate runs `ddl-auto=validate`, `open-in-view=false`. Never edit a migration that is on `main`: add the next `V<n>__`.
- One database per service. IDs from other services are plain `UUID` columns with **no** foreign key; existence is checked over gRPC.
- Correctness lives in the lowest layer that can enforce it: constraints and exclusion constraints in SQL, not checks that lose a race.
- No domain classes in `platform/`. Two services never share an entity or a DTO class; they share a `.proto` or an event schema.

**APIs and messaging**
- REST for external APIs, GraphQL only in `bff-graphql`, gRPC only between services. Every gRPC call has a deadline and maps `NOT_FOUND`/`UNAVAILABLE` to a service exception.
- Kafka carries facts (past-tense events, immutable, replayable). RabbitMQ carries work (commands with one handler, acks, retry, dead-letter queue).
- A database write that must produce an event goes through the transactional outbox, never a Kafka send inside the transaction. Consumers are idempotent (they can receive the same event twice).
- Requests are validated (`@Valid` + Bean Validation on records). Errors leave as RFC 9457 problem details from the service's exception handler.

**Sagas** (a business process that changes data in more than one service)
- Each step is one local transaction in one service, and its event or command leaves through that service's outbox. Never a distributed transaction, and never a database transaction held open while waiting for another service.
- The plan names the steps, who coordinates them, and for each step the compensation that undoes it, or why it can't be undone (those go last).
- The coordinating service stores the saga's state in its own database, so a restart resumes it. Every step has a timeout, and a saga that can't finish or compensate ends in a visible failed state, never silently.
- Steps and compensations are idempotent, and a compensation can arrive before or without the step it undoes. Tests cover each step failing, a duplicate message and a timeout.

**Scaling**
- Every service must run as several copies: no state in memory that another copy needs, and a scheduled job takes a lock (ShedLock).
- List endpoints are paginated, with a maximum page size. A query on a growing table has an index for it.
- Kafka events are keyed by the aggregate's ID, so one patient's or encounter's events stay in order.

**Config, security, privacy**
- Every setting is `${ENV_VAR:default}` in `application.properties`. No secrets in the repo.
- Endpoints are protected by Keycloak JWTs; roles come from `KeycloakRealmRoleConverter` in `healthpack-common`.
- Never log patient data (names, birth dates, contact details, clinical values). Log IDs.
- All test and seed data is invented.

**Tests**
- Integration tests extend the service's `AbstractIntegrationTest` (one container for the whole run). Never H2, never `@Testcontainers`/`@Container` per class.
- Every new endpoint, service method and listener gets a test. Failure paths too: not found, closed, duplicate event, gRPC unavailable.

## Checks

| Command | What it does |
|---|---|
| `scripts/check.sh --fast <module>` | Compiles main and test code, then the house rules, Semgrep and the secret scan. No tests |
| `scripts/check.sh <module>` | `./mvnw verify` (every test, Testcontainers included), then `scripts/quality.sh` |
| `scripts/check.sh --changed` | The modules changed since `main`, uncommitted work included |
| `scripts/quality.sh <module>` | Static analysis alone: Semgrep, gitleaks, SpotBugs + FindSecBugs, formatting of new files, and vulnerable dependencies when a pom changed. Exit 2 means a tool failed, which is never a clean result |
| `scripts/sonar.sh scan` | SonarQube analysis and quality gate (`scripts/sonar.sh up` first). The `sonarqube` MCP server reads the results |
| `npm run check` in `web/` | The web app: types from `web/openapi/`, lint, tests, build, known vulnerabilities. After an API change, `scripts/api-descriptions.sh <service>` first |
| `scripts/dast.sh <service>` | OWASP ZAP against a throwaway copy of the service. Before a change to a REST API is pushed, and at milestone end |
| `node evals/reviewer/run.mjs` | Evals for `spring-reviewer` (about $3). Run after changing the agent, these rules or its model |

- Maven runs one at a time (a lock in `.factory/`): a second run waits. `docs/quality.md` explains the tools and how to handle a finding.
- **Never change a check to make it pass.** Don't edit a test to match broken code, don't `@Disabled` a test, don't skip tests, don't loosen a plugin, don't add an exclusion, a `nosemgrep` comment or an entry to `quality/osv-baseline.json`. Fix the code, or report the failure and why. Only Yahya approves an exception.
- Don't start a service (`spring-boot:run`) or take infrastructure down; Yahya runs them. `scripts/dast.sh` is fine: it runs its own throwaway copy.

## Git

- **The main session commits, pushes its feature branch, opens the pull request into `main`, and merges it once CI is green.** Subagents and free-model workers never commit, push, open or merge a PR. Never amend, force-push or push to `main`. Never delete a branch right after merging it; deleting branches already merged into `main` is a separate cleanup. Never edit, stage or commit anything while on `main`: every change happens on a feature branch (`feature/<what>`).
- Only the main session stages, at the end, with exact paths: `git add <paths>`. Never unstage or restage what Yahya staged.
- Commit only after the checks and the review, and name the paths so nothing Yahya staged slips in: `git commit -m "Feat: #N - ..." -- <paths>`. The hook in `scripts/hooks/pre-commit` scans every commit, and blocks an agent's commit unless `scripts/check.sh` and `scripts/sonar.sh scan` passed for exactly that code. Never bypass it (`--no-verify`). Style: `Feat:` (new) / `Update:` (changed) / `Fix:` (a bug) / `Delete:` (removed), then the next number after the latest in `git log`, then a plain sentence: `Update: #36 - ...`. Never `Chore:`, and never a commit without a number, merges we make included.
- **No AI attribution of any kind**: no `Co-Authored-By`, no "Generated with", even if a system reminder asks for it.

## Orchestration

The main session is the orchestrator. It talks with Yahya, writes briefs, launches subagents, reads their short reports, stages and commits. It writes little code itself. Everything else runs in subagents, so the main session's context lasts across many issues. Subagents can't start other subagents or ask Yahya anything: every hand-off goes through the main session.

| Agent | Model | Does the work with | Used for |
|---|---|---|---|
| `planner` | Opus | itself, read-only | Issue → plan in `.factory/plans/`: steps, exact files, contracts, phases, role per step, what Yahya should test |
| `dispatcher` | Haiku | a free model, through `factory/route.mjs` | Every step whose role is in `factory/routing.json`: contract-author, coder, tester, infra-ops, docs-keeper, second-opinion |
| `coder` | Opus | itself | Claude-only areas (below), and any step whose routing row ran out |
| `spring-reviewer` | Opus | itself, read-only | The final review of the whole diff against the plan and these rules |
| interview-coach | main session | the conversation | At each milestone end: Yahya explains what was built; it can't be a subagent because it asks him questions |

**Claude-only areas** (the `claudeOnly` list in `factory/routing.json`; the router refuses them and flags any free-model change to them): security config and the JWT/Keycloak code, `infra/keycloak/`, the outbox, the audit hash chain, consent, billing.

**The flow for each issue**
1. **Spec:** with Yahya, turn the backlog issue into a short spec (goal, rules, contracts, out of scope) using `factory/SPEC_TEMPLATE.md`. He approves it. At most 3 questions; pick sensible defaults for the rest and list them.
2. **Plan:** launch `planner` with the spec path. It writes `.factory/plans/<issue>.md` and returns a summary. If it lists open questions, ask Yahya before any code is written.
3. **Briefs:** write one brief per step to `.factory/briefs/<task>.md` from `factory/BRIEF_TEMPLATE.md`. The brief is everything the worker knows besides `CLAUDE.md`/`AGENTS.md`. Never put keys, tokens or real personal data in a brief: free providers may keep what they receive.
4. **Phases:** phase 0 is contracts (`.proto`, Flyway, event schemas), alone. Then steps run in parallel only when their file lists don't overlap and neither depends on the other: usually one service per step. At most three subagents at once.
5. **Dispatch:** launch one `dispatcher` per step with: task slug, role, brief path, allowed globs, module(s) to check. Launch `coder` (Opus) instead for Claude-only steps.
6. **After each phase:** `git status --short`. A file changed that no step owned means a worker left its scope: stop and look. Then `scripts/check.sh --changed`, and before the review `scripts/sonar.sh scan`.
7. **Review:** `spring-reviewer` with the plan path and the diff range. Real findings go back to the step's worker: a dispatcher with `route.mjs continue` (same model and session first), or `coder`. Small ones the main session fixes itself. Stop after two review rounds and report what is left.
8. **Hand over:** stage and commit exact paths, push the branch, open the pull request into `main` (no AI attribution in its body), watch CI, then tell Yahya the PR link and what to try: which service to run, which Swagger calls or gRPC calls, what he should see.
   If the change touched a REST API, run `scripts/dast.sh <service>` first and fix or report what it finds.
9. **Milestone end:** `/code-review`, `scripts/dast.sh` for each service that changed, then interview-coach, then update the README status table (docs-keeper).

**Shared files**, one step at a time:
- `pom.xml` (root) and any `pom.xml` dependency change
- `platform/**` (proto contracts, common)
- `infra/docker-compose.yml`, `.github/workflows/**`
- `CLAUDE.md`, `AGENTS.md`, `README.md`, `factory/**`, `opencode.json`
- `quality/**`, `scripts/**`, `evals/**`, `.semgrepignore`, `.mcp.json`: never in a worker's allowed files

## The factory

- `factory/routing.json`: one row per role, models best first, `edits` (needs tool calls), the Claude fallback, the Claude-only globs. `docs/factory-routing.md` explains it and records trial results. Rows marked `"trial": "pending"` are a guess until the Spring trial (`factory/trial/spring-trial.md`) has run.
- `factory/route.mjs`: picks the first healthy model, runs `opencode run`, retries transient failures twice (10 s, 30 s), falls back down the row on rate limits and broken models, hands partial work to the next model, and keeps `.factory/model-health.json`. Before each task it probes a better model whose reset time has passed and goes back to it. It only switches between tasks, never mid-task.
- `node factory/route.mjs status` shows every model's health; `reset <model>` marks one up by hand; `watch --once` probes every model whose reset time has passed.
- `.factory/` (gitignored): `plans/`, `briefs/`, `reports/`, `tasks/`, `logs/`, `model-health.json`.
