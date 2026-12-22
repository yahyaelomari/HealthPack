# Brief template

The main session copies this to `.factory/briefs/<task>.md` for each plan step. The brief plus `CLAUDE.md`/`AGENTS.md` is everything the worker knows: if it isn't written here, the worker doesn't know it. Cheaper models follow literal instructions well and fill gaps badly, so be literal. Never put keys, tokens or real personal data in a brief.

```
# <task slug>   (issue #<n>, plan step <k>, role <role>)

OBJECTIVE
One or two sentences: what exists when you are done.

CONTEXT
- Service: <service> (port <http>/<grpc>). Reference for style: services/clinical-service.
- Why this exists, in one or two sentences.
- What the earlier steps already built that you build on (file paths).

FILES
May edit:
- <exact path or one-service glob>
Read only:
- <paths to look at for types, examples, contracts>

CONTRACTS (implement exactly; do not change)
<proto messages, migration SQL, event JSON schema, endpoint: method, path, request/response records, status codes>

RULES
- Follow CLAUDE.md "Code rules". The ones that matter most here: <2–4 rules picked for this step>
- <the risks the plan listed for this step, as "Don't …" lines>

DONE WHEN
- <checkable outcome>
- <checkable outcome>
- scripts/check.sh --fast <module> passes   [and/or: scripts/check.sh <module> passes]

DO NOT
- Edit any file not under "May edit". Touch git. Edit tests or build config to pass. Add dependencies.

REPORT (10 lines max)
Files changed, tests added, check result, anything unsure or not done.
```
