# AGENTS.md

Rules for every coding agent that is not Claude Code: the OpenCode workers the factory starts. Claude Code reads `CLAUDE.md` directly.

1. **Read `CLAUDE.md` before any task.** Its stack, layout, code rules and checks apply to you. Its Git and Orchestration sections are for Claude Code only.
2. **Your brief is the task.** It has OBJECTIVE, CONTEXT, FILES (may edit / read only), CONTRACTS, RULES, DONE WHEN, DO NOT and REPORT. Do exactly that, nothing more.
3. **Edit only the files under "May edit".** If the task needs another file, stop and say which one and why in your report. Never touch a file outside the list "to be safe" or "to tidy up".
4. **Never** stage, commit, push, merge, switch branches, read `.env*` or key files, start a service (`spring-boot:run`), take containers or volumes down, or edit a test, a check or a build plugin config to make the checks pass. Don't add a dependency or change a `pom.xml` unless the brief says to.
5. **Never put real personal data anywhere.** Test and seed data are invented: names like "Test Patient", obviously fake phone numbers and emails on `example.com`.
6. If the brief starts with a NOTE FROM THE ORCHESTRATOR about a previous worker, read the files it lists first and finish that work instead of starting over.
7. Format new Java files with `scripts/quality.sh --format`. Never edit `quality/`, `scripts/` or `evals/`, and never silence a finding with a `nosemgrep` comment, `@SuppressFBWarnings` or an exclusion: fix it, or report it.
8. Before reporting, run `scripts/check.sh --fast <module>` for every module you changed and fix what your change broke. If the brief says to, run the full `scripts/check.sh <module>` too.
9. **Report in 10 lines at most:** files changed, tests added, the check result (paste the failing lines if any), and anything unsure or not done. No summary of the brief, no praise of your own work.
