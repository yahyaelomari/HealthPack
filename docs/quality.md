# Code quality and security checks

Everything is free and runs on this machine. Scanner images are pinned by digest in `quality/images.env`.

| Tool | Finds | Runs in |
|---|---|---|
| Semgrep, house rules (`quality/semgrep/healthpack.yml`) | Broken CLAUDE.md rules: a Kafka send inside a transaction, a gRPC call with no deadline, H2, disabled tests, patient data in logs, a foreign key to another service, Hibernate owning the schema | every `check.sh` |
| Semgrep packs (`p/java`, `p/owasp-top-ten`, `p/secrets`) | Common Java and OWASP patterns | every `check.sh` |
| gitleaks | Secrets | every `check.sh` |
| SpotBugs + FindSecBugs | Java bugs and security bugs in the bytecode | full `check.sh` |
| Spotless (palantir-java-format) | Formatting, only of Java files that are new since `main` | full `check.sh` |
| OSV-Scanner | Dependencies with known vulnerabilities, from a Maven SBOM | whole repo, or when a pom changed |
| SonarQube Community Build | Maintainability, duplication, coverage, quality gate over time | `scripts/sonar.sh scan`, before the review |
| OWASP ZAP | The running API: injection, server errors, headers | `scripts/dast.sh <service>`, milestone end |
| Playwright | The whole system, as people use it in a browser ([docs](end-to-end-tests.md)) | `scripts/images.sh`, then `scripts/e2e.sh`, milestone end |
| JMeter | Speed, two copies of a service, and 100 people who want the same time ([docs](load-tests.md)) | `scripts/images.sh`, then `scripts/load.sh`, milestone end |

Details of the last run are in `.factory/quality/` and `.factory/dast/<service>/`.

## When they run

| When | What | Blocks |
|---|---|---|
| Every commit | Semgrep and gitleaks, on exactly the content being committed | The commit |
| An agent's commit | Also: `check.sh` and the SonarQube gate must have passed for exactly this code (stamps in `.factory/stamps/`) | The commit |
| Before pushing a REST API change | `scripts/dast.sh <service>` | Nothing: the agent fixes or reports |
| Pull request, and `main` | GitHub Actions (`.github/workflows/ci.yml`): tests then the SonarCloud gate (`build`), `quality.sh` (`quality`), and `dast.sh` for each service with an API (`dast`), a backup that is restored (`backups`), and the main flows in a browser with the new images (`images`). On `main`, those images are then published | The merge, once the jobs are required checks on GitHub |

Turn the hook on once per clone: `git config core.hooksPath scripts/hooks`. It needs Docker. After changing `scripts/hooks/` or `scripts/stamp.sh`, run `scripts/test-hook.sh`.

The hook scans a copy of the staged files, made into a git repository: Semgrep applies a rule's `paths:` include and exclude only inside one.

### SonarCloud in CI

SonarQube on `localhost:9100` is for agents; GitHub can't reach it, so CI uses SonarCloud with the same `sonar.*` settings from the root `pom.xml`. One-time setup: import the repository on sonarcloud.io, turn off its Automatic Analysis (CI does the analysis), and add the token as the repository secret `SONAR_TOKEN`. The organisation and project key default to `yahyaelomari` and `yahyaelomari_HealthPack`; the repository variables `SONAR_ORGANIZATION` and `SONAR_PROJECT_KEY` override them. Without the secret (a fork's pull request) the step is skipped.

### ZAP

`dast.sh` starts the real services beside the one it attacks: patient-service for any that reads `PATIENT_GRPC_TARGET`, and so on. So gRPC calls answer instead of failing with 503. Redis starts where it is used. `bff-graphql` has no OpenAPI spec, so ZAP reads its GraphQL schema, and `quality/dast/graphql.py` sends the queries of the web app first. ZAP runs with `-silent` (no update check, news or telemetry), which also stops it hanging at start. Run one scan at a time: two at once, or one beside a SonarQube scan, starve ZAP and it never starts. In CI each service's report is attached to the run as `zap-<service>`.

## Exit codes

0 clean, 1 findings, **2 a tool failed**. Never read 2 as clean. OSV-Scanner taught us this: given bare pom files it can't resolve the modules and reports zero vulnerabilities, so `quality.sh` feeds it a resolved SBOM and refuses an SBOM that is suspiciously small.

`TOOL FAILED` for Semgrep with an empty error file mostly means that it couldn't fetch its rules from semgrep.dev. Some routers don't find that name. `SCAN_DNS=1.1.1.1` in front of the command, or of `git commit`, makes the scans ask another name server.

## A finding you think is wrong

Workers don't silence findings; they report them. When Yahya agrees it is a false positive, add the narrowest exclusion, with the reason next to it, in `quality/spotbugs-exclude.xml` or the Semgrep rule's `paths`.

`quality/osv-baseline.json` lists the vulnerable dependencies that were there on 2026-12-21. They don't fail the check, but they are printed every time: they are debt, not approved. A new one fails. After upgrading, refresh it with `scripts/quality.sh --deps; python3 -I quality/osv-report.py .factory/quality/osv.json quality/osv-baseline.json --write`.

## MCP servers

`.mcp.json` connects three. Approve them once in Claude Code, then check them with `/mcp`.

| Server | Agents use it for | Needs |
|---|---|---|
| `sonarqube` | Maintainability, duplication, coverage, security hotspots, quality gate. Read-only | `scripts/sonar.sh up` |
| `semgrep` | Trying one rule or pattern (`semgrep_scan_with_custom_rule`). `semgrep_scan` refuses to run with metrics off; use `scripts/quality.sh --fast` | Docker |
| `playwright` | Checking pages in a throwaway Chrome profile: Swagger, Keycloak, later the frontend | Chrome, Node |

They help agents look; the scripts above decide pass or fail. No tool can prove a saga or a design scales: those rules are in `CLAUDE.md`, the `planner` writes the saga table, and `spring-reviewer` and the failure tests check it.

## SonarQube

`scripts/sonar.sh up` starts it on http://localhost:9100 (MinIO has 9000). User `admin`; the password and token are in `~/.config/healthpack/sonar.env`, outside the repo. The MCP server in `.mcp.json` is read-only, so an agent can't dismiss an issue. Community Build has no branch analysis: all scans go to one project, and its gate judges code that is new since the first scan. It uses up to 3 GB of RAM; `scripts/sonar.sh down` stops it.

## DAST

`scripts/dast.sh` starts its own Postgres, Keycloak and service on a private Docker network and removes them afterwards. It never touches the development databases. It gives ZAP valid UUIDs and loads `quality/dast/<service>.sql`, because otherwise ZAP sends the text `id` as an ID and only ever tests input parsing. Add such a file for each service.

## Assistant evals

`evals/assistant/` asks the AI assistant 21 questions through the service's real code. [ai-assistant.md](ai-assistant.md) explains them. Run them after a change to its instructions, the search or the model.

## Reviewer evals

`evals/reviewer/` measures `spring-reviewer` on 20 small changes: seeded bugs, weakened tests, plans not followed, bugs this repository really had, and correct changes (false alarms). The report has recall, severity accuracy, false alarms, consistency (`--repeat 3`), cost and time. Grading is plain matching by file and category, with no model as judge.

- `--check` builds every case and tests the grader, free. A normal run costs about $3.
- When the reviewer misses a real bug, add it to `cases.mjs`. That is how the set gets harder.
- A miss can be the case's fault: read the findings in `.factory/evals/` before changing the agent.
