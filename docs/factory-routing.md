# Factory routing

Which model does which kind of HealthPack task, and what happens when one stops answering. The machine-readable table is `factory/routing.json`; `factory/route.mjs` reads it. This page explains it and keeps the evidence. Edit both together.

## Who does what

| Role | Needs tool calls | Done by | Claude fallback when the row runs out |
|---|---|---|---|
| planner | — | `planner` subagent (Opus) | — |
| contract-author | yes | free model via `dispatcher` | `coder` (Opus) |
| coder | yes | free model via `dispatcher` | `coder` (Opus) |
| tester | yes | free model via `dispatcher` | `coder` (Opus) |
| infra-ops | yes | free model via `dispatcher` | `coder` (Sonnet) |
| docs-keeper | yes | free model via `dispatcher` | `coder` (Sonnet) |
| second-opinion | no (the diff goes in the prompt) | free model via `dispatcher` | skipped: `spring-reviewer` still runs |
| Claude-only areas | — | `coder` (Opus) | — |
| final review | — | `spring-reviewer` (Opus) | — |

**Claude-only areas** (`claudeOnly` in `routing.json`): security config and JWT/Keycloak code, `infra/keycloak/`, the outbox, the audit hash chain, consent, billing. The router refuses an exact Claude-only path in `--allow`, and flags any change a free model makes there (exit 5).

## The rows (provisional)

The order in `routing.json` is a guess from the Luau trial of 2026-12-13 and from what the providers did then. Every row is marked `"trial": "pending"` until the Spring trial (`factory/trial/spring-trial.md`) has run. The `opencode/*` free models sit at the end of the code rows because they were the best in the Luau trial; remove them if you only want OmniRoute and FreeLLMAPI.

Live check on 2026-12-21 (router smoke test, `second-opinion` row): FreeLLMAPI `nemotron-3-ultra-550b` returned 429 (rate limited), OmniRoute `auto/kimi` 502 and `auto/gpt` 503 (their upstream was down), FreeLLMAPI `gemini-3.1-flash-lite` answered correctly. So most rows will start on their lower models until OmniRoute's upstream comes back; the router moves back up on its own.

Known from 2026-12-13, to verify:
- OmniRoute `auto/*` and `coding` did not answer that day (Coarena was in maintenance). The router will find out on its own: the first failures mark them down and it moves on.
- FreeLLMAPI `nemotron-3-ultra-550b` makes tool calls and finishes tasks, but left real bugs (leaked connections, client clocks, a rate-limit bypass).
- FreeLLMAPI `qwen-3.8-27b` and `gpt-oss-120b` use up Cloudflare's free daily allowance in a few steps; GPT OSS returned empty replies. Not in any row.
- FreeLLMAPI `gemini-3.1-flash-lite` can't write files through OpenCode and allows 20 requests a day: text-only rows only.
- `opencode/deepseek-v4.1-flash-free` has a usage cap; when reached, the wait was about 7.4 hours. The router reads that wait from the error and marks the model down until then.

## What the router does

```
pick: first model in the row that is up, or whose reset time has passed and answers a 5-token probe.
      A model whose provider can be probed and that hasn't answered in 10 minutes gets a pre-flight probe too.
run:  timeout 1500 opencode run --auto -m <model> --session ses_<task>_<model> "<brief>" < /dev/null
      stall watchdog: no output and no file change for 5 minutes → kill the run early
      (OpenCode retries 429s and 5xx silently, so a rate-limited run looks like a silent hang)
      │
      ├─ ok (files changed / real answer) ............ mark up, done (exit 0)
      ├─ timed out but files changed ................. stop, verify the files (exit 2): runs often finish then hang
      ├─ timeout or stall with no changes ............ probe the provider to learn why: 429 → rate limited,
      │                                                 401/404 → broken, 5xx → provider down (next model), OK → retry
      ├─ OpenCode refuses the command line ........... stop (exit 4); no model is marked down
      ├─ 5xx, network, empty, no changes ............. retry the same model and session: after 10 s, then 30 s
      │                                                 3 failures → mark down (cooldown 15 min, doubling, max 6 h)
      ├─ 429, quota, usage cap ....................... no retry: mark down until the reset time in the error
      │                                                 (Retry-After, "try again in …", reset timestamp), else cooldown
      ├─ 401/403, unknown model ...................... mark broken: never tried again until `route.mjs reset`
      └─ "does not support tools" .................... mark tools=false: skipped for roles that edit files
      then: next model in the row; if the failed run left changes, the brief starts with a note listing them
      row empty → exit 3: the dispatcher reports EXHAUSTED, the main session gives the step to a Claude coder
```

**The watcher** is lazy: nothing polls in the background. Every `pick` walks the row from the top, so as soon as a better model's reset time has passed, the next task probes it (one 5-token request) and goes back to it. A running task never changes model because a better one came back. `node factory/route.mjs watch --once` probes every model whose reset time has passed, if you want to know before the next task; `watch --interval 600` keeps doing it.

The probe only works for providers with a `baseURL` in `~/.config/opencode/opencode.jsonc` (OmniRoute, FreeLLMAPI, Coarena). Built-in `opencode/*` models can't be probed: once their reset time passes, the router simply tries them.

## Commands

```
node factory/route.mjs status                 every model: state, down until, failures, reason
node factory/route.mjs pick --role coder      which model the next coder task would get (probes included)
node factory/route.mjs watch --once           probe models whose reset time has passed
node factory/route.mjs reset <provider/model> mark a model up by hand (after fixing a key or a config)
```

State lives in `.factory/model-health.json` (gitignored). Task records are in `.factory/tasks/`, full worker output in `.factory/logs/<task>/`.

## Trial results

| Date | Model | Time | Check | Review findings | Verdict |
|---|---|---|---|---|---|
| — | — | — | — | not run yet | — |

## Rules for changing the table

- A model enters a row only after a trial or a real task it finished well; record the evidence above.
- Text-only models (no tool calls) only go in `edits: false` rows.
- Never route a provider whose access isn't through Yahya's own keys or an official free tier.
- Briefs never carry keys, tokens or real personal data: free providers may keep what they receive.
