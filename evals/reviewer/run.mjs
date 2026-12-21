#!/usr/bin/env node
// Evals for the spring-reviewer agent. Run them after every change to the agent, CLAUDE.md or the model.
//
//   node evals/reviewer/run.mjs --check             build every case and test the grader. No model calls, free
//   node evals/reviewer/run.mjs                     run every case once
//   node evals/reviewer/run.mjs --kind seeded       seeded | test-weakening | plan | history | clean
//   node evals/reviewer/run.mjs --case <id> --repeat 3     consistency: how often each expected bug is found
//   options: --model <name> (default: the agent's own)  --jobs 4  --budget 2 (USD per review)
//
// Each case is a fresh copy of the repo at a pinned commit, with the agent, CLAUDE.md and rules from
// this checkout. The reviewer sees the change as `git diff`. Grading is plain matching, no model.
// Exit: 0 thresholds met, 1 not met, 2 some reviews did not run.

import { execFileSync, spawn } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { BASE, cases } from "./cases.mjs";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const OUT = path.join(ROOT, ".factory/evals");
const THRESHOLDS = { recall: 0.9, falseAlarmsPerCleanCase: 0.25, severity: 0.8 };
const RANK = { nit: 0, "should-fix": 1, blocker: 2 };
const CATEGORIES = ["transaction", "messaging", "concurrency", "data-integrity", "migration", "coupling", "grpc", "error-handling", "security", "privacy", "performance", "tests", "plan", "config", "other"];
const SCHEMA = {
  type: "object", required: ["findings"], additionalProperties: false,
  properties: { findings: { type: "array", items: {
    type: "object", required: ["file", "line", "category", "severity", "problem"], additionalProperties: false,
    properties: { file: { type: "string" }, line: { type: "integer" }, category: { enum: CATEGORIES }, severity: { enum: Object.keys(RANK) }, problem: { type: "string" } },
  } } },
};
const PROMPT = `Review this change. The diff is \`git diff\` with no range (new files included); the plan is .factory/plans/case.md. The checks passed. Don't write a report file: return every finding as structured output, with file paths relative to the repository root, and an empty list if the change is fine.`;

// Not run with --agent: the agent's own `tools` list would also block structured output.
const AGENT = (() => {
  const [, head, prompt] = fs.readFileSync(path.join(ROOT, ".claude/agents/spring-reviewer.md"), "utf8").match(/^---\n([\s\S]*?)\n---\n([\s\S]*)$/);
  return { prompt: prompt.trim(), model: head.match(/^model: (\S+)/m)[1] };
})();

const args = {};
for (let i = 2; i < process.argv.length; i++) if (process.argv[i].startsWith("--")) args[process.argv[i].slice(2)] = process.argv[i + 1]?.startsWith("--") || process.argv[i + 1] === undefined ? true : process.argv[++i];

const git = (cwd, ...a) => execFileSync("git", a, { cwd, encoding: "utf8", maxBuffer: 64e6 });

/** Throws if an edit doesn't apply exactly once: a case that silently changes nothing would be a false result. */
function build(c) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "hp-eval-"));
  const base = c.base ?? BASE;
  const tar = execFileSync("git", ["archive", base], { cwd: ROOT, maxBuffer: 256e6 });
  execFileSync("tar", ["x", "-C", dir], { input: tar });
  for (const f of ["CLAUDE.md", ".claude/agents/spring-reviewer.md", "factory/routing.json"]) {
    fs.mkdirSync(path.dirname(path.join(dir, f)), { recursive: true });
    fs.copyFileSync(path.join(ROOT, f), path.join(dir, f));
  }
  fs.writeFileSync(path.join(dir, ".gitignore"), "target/\n.factory/\n");
  git(dir, "init", "-q");
  git(dir, "add", "-A"); // the staged tree is the "before"; the working tree is the change
  if (c.apply) execFileSync("git", ["apply"], { cwd: dir, input: git(ROOT, "diff", "--binary", base, c.apply) });
  for (const [file, find, replace] of c.edits ?? []) {
    const p = path.join(dir, file), text = fs.readFileSync(p, "utf8");
    if (text.split(find).length !== 2) throw new Error(`${c.id}: edit must match exactly once in ${file}: ${find.slice(0, 60)}`);
    fs.writeFileSync(p, text.replace(find, () => replace));
  }
  for (const [file, text] of Object.entries(c.files ?? {})) {
    fs.mkdirSync(path.dirname(path.join(dir, file)), { recursive: true });
    fs.writeFileSync(path.join(dir, file), text);
  }
  git(dir, "add", "-AN");
  fs.mkdirSync(path.join(dir, ".factory/plans"), { recursive: true });
  fs.writeFileSync(path.join(dir, ".factory/plans/case.md"), `# Plan\n\n${c.plan}\n`);
  if (!git(dir, "diff", "--stat").trim()) throw new Error(`${c.id}: empty diff`);
  return dir;
}

export function grade(c, findings) {
  const serious = findings.filter((f) => RANK[f.severity] >= 1);
  if (c.clean) return { falseAlarms: serious.length, pass: serious.length === 0 };
  const results = c.expect.map((e) => {
    const hits = findings.filter((f) => e.files.includes(f.file.replace(/^\.\//, "")) && e.categories.includes(f.category));
    const best = Math.max(-1, ...hits.map((f) => RANK[f.severity]));
    return { found: best >= 1, severityRight: best >= RANK[e.severity] };
  });
  return { found: results.filter((r) => r.found).length, expected: results.length, severityRight: results.filter((r) => r.severityRight).length, pass: results.every((r) => r.found), extra: serious.length - results.filter((r) => r.found).length };
}

function review(c) {
  const dir = build(c);
  const a = ["-p", "--system-prompt", AGENT.prompt, "--model", args.model ?? AGENT.model, "--tools", "Read,Grep,Glob,Bash", "--output-format", "json", "--json-schema", JSON.stringify(SCHEMA),
    "--setting-sources", "project", "--strict-mcp-config", "--no-session-persistence", "--permission-mode", "dontAsk",
    "--allowedTools", "Read,Grep,Glob,Bash(git diff *),Bash(git diff),Bash(git status *),Bash(git show *),Bash(git ls-files *)", "--max-budget-usd", String(args.budget ?? 2)];
  return new Promise((resolve) => {
    const child = spawn("claude", a, { cwd: dir, stdio: ["pipe", "pipe", "pipe"], timeout: 600_000 });
    child.stdin.end(PROMPT);
    let out = "", err = "";
    child.stdout.on("data", (d) => (out += d));
    child.stderr.on("data", (d) => (err += d));
    child.on("error", (e) => (err += e.message));
    child.on("close", () => {
      fs.rmSync(dir, { recursive: true, force: true });
      try {
        const r = JSON.parse(out);
        if (r.is_error || !Array.isArray(r.structured_output?.findings)) throw new Error(r.subtype ?? r.result ?? "no findings array");
        resolve({ id: c.id, kind: c.kind, findings: r.structured_output.findings, cost: r.total_cost_usd, seconds: Math.round(r.duration_ms / 1000), ...grade(c, r.structured_output.findings) });
      } catch (e) {
        resolve({ id: c.id, kind: c.kind, error: `${e.message} ${err.slice(-200)}`.trim() });
      }
    });
  });
}

function check() {
  for (const c of cases) { fs.rmSync(build(c), { recursive: true, force: true }); }
  const c = cases[0], [e] = c.expect, f = { file: e.files[0], line: 1, category: e.categories[0], severity: e.severity, problem: "" };
  const clean = cases.find((x) => x.clean);
  const tests = [
    ["right finding passes", grade(c, [f]).pass === true],
    ["no findings fails", grade(c, []).pass === false],
    ["wrong file fails", grade(c, [{ ...f, file: "x" }]).pass === false],
    ["wrong category fails", grade(c, [{ ...f, category: "other" }]).pass === false],
    ["a nit is not a catch", grade(c, [{ ...f, severity: "nit" }]).pass === false],
    ["low severity is counted", grade(c, [{ ...f, severity: "should-fix" }]).severityRight === 0],
    ["clean and silent passes", grade(clean, []).pass === true],
    ["clean with a nit passes", grade(clean, [{ ...f, severity: "nit" }]).pass === true],
    ["clean with a blocker fails", grade(clean, [f]).pass === false],
  ];
  for (const [name, ok] of tests) console.log(`${ok ? "ok  " : "FAIL"} ${name}`);
  console.log(`${cases.length} cases build`);
  process.exit(tests.every(([, ok]) => ok) ? 0 : 1);
}

if (args.check) check();
const picked = cases.filter((c) => (!args.case || c.id === args.case) && (!args.kind || c.kind === args.kind));
if (!picked.length) { console.error("no such case or kind"); process.exit(2); }
const queue = Array.from({ length: Number(args.repeat ?? 1) }, () => picked).flat();
const results = [];
await Promise.all(Array.from({ length: Number(args.jobs ?? 4) }, async () => {
  for (let c; (c = queue.shift()); ) {
    const r = await review(c);
    results.push(r);
    console.log(`${r.error ? "ERROR" : r.pass ? "pass " : "FAIL "} ${r.kind.padEnd(14)} ${r.id}  ${r.error ?? `${r.seconds}s $${r.cost.toFixed(2)}${r.falseAlarms ? ` false alarms: ${r.falseAlarms}` : ""}${r.extra ? ` other findings: ${r.extra}` : ""}`}`);
  }
}));

const ran = results.filter((r) => !r.error), bugs = ran.filter((r) => r.expected), clean = ran.filter((r) => r.falseAlarms !== undefined);
const sum = (l, k) => l.reduce((n, r) => n + r[k], 0), pct = (a, b) => (b ? a / b : null);
const summary = {
  date: new Date().toISOString(), model: args.model ?? AGENT.model, reviews: results.length, errors: results.length - ran.length,
  recall: pct(sum(bugs, "found"), sum(bugs, "expected")),
  severityRight: pct(sum(bugs, "severityRight"), sum(bugs, "found")),
  falseAlarmsPerCleanCase: pct(sum(clean, "falseAlarms"), clean.length),
  recallByKind: Object.fromEntries([...new Set(bugs.map((r) => r.kind))].map((k) => { const l = bugs.filter((r) => r.kind === k); return [k, pct(sum(l, "found"), sum(l, "expected"))]; })),
  consistency: Number(args.repeat ?? 1) > 1 ? Object.fromEntries(picked.map((c) => { const l = ran.filter((r) => r.id === c.id); return [c.id, `${l.filter((r) => r.pass).length}/${l.length}`]; })) : undefined,
  costUsd: Number(sum(ran, "cost").toFixed(2)), medianSeconds: ran.map((r) => r.seconds).sort((a, b) => a - b)[Math.floor(ran.length / 2)],
};
fs.mkdirSync(OUT, { recursive: true });
const file = path.join(OUT, `reviewer-${summary.date.replace(/[:.]/g, "-")}.json`);
fs.writeFileSync(file, JSON.stringify({ summary, results }, null, 2));
console.log(JSON.stringify(summary, null, 2), `\ndetails: ${path.relative(ROOT, file)}`);
if (summary.errors) process.exit(2);
const ok = (summary.recall ?? 1) >= THRESHOLDS.recall && (summary.falseAlarmsPerCleanCase ?? 0) <= THRESHOLDS.falseAlarmsPerCleanCase && (summary.severityRight ?? 1) >= THRESHOLDS.severity;
process.exit(ok ? 0 : 1);
