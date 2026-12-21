#!/usr/bin/env node
// HealthPack model router.
//
// Picks the best healthy model for a role from factory/routing.json, runs an
// OpenCode worker on it, retries transient failures, falls back down the row
// when a model is rate-limited or broken, and records every model's health in
// .factory/model-health.json so later tasks go back to a better model once its
// limit has reset (checked lazily, with one cheap probe, only between tasks).
//
//   node factory/route.mjs run      --role coder --task 34-patient-events --brief .factory/briefs/34-patient-events.md
//                                   [--allow "services/patient-service/**,..."] [--detach]
//   node factory/route.mjs wait     --task 34-patient-events [--timeout 540]
//   node factory/route.mjs continue --task 34-patient-events --message-file .factory/briefs/34-fix.md [--detach]
//   node factory/route.mjs pick     --role coder              (dry run: which model would be used, probes included)
//   node factory/route.mjs status                             (health of every model in the table)
//   node factory/route.mjs watch    [--once] [--interval 600] (probe models whose reset time has passed)
//   node factory/route.mjs reset    <provider/model>          (mark a model up by hand)
//
// Exit codes: 0 ok · 2 partial (timed out or dropped with files changed: verify them)
//             3 exhausted (every model in the row failed: hand the task to a Claude subagent)
//             4 usage or refused brief · 5 files changed outside the allowed scope
//             10 wait: still running · 11 wait: worker process died

import { spawn, spawnSync } from "node:child_process";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const STATE = path.join(ROOT, ".factory");
const HEALTH = path.join(STATE, "model-health.json");
const TASKS = path.join(STATE, "tasks");
const LOGS = path.join(STATE, "logs");
const ROUTING_FILE = path.join(ROOT, "factory", "routing.json");
const OPENCODE_CONFIG = process.env.OPENCODE_CONFIG_FILE ?? path.join(os.homedir(), ".config/opencode/opencode.jsonc");

const EXIT = { ok: 0, partial: 2, exhausted: 3, usage: 4, scope: 5, running: 10, crashed: 11 };

// ─── small helpers ──────────────────────────────────────────────────────────

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const now = () => Date.now();
const iso = (ms) => new Date(ms).toISOString();
const slug = (s) => s.replace(/[^A-Za-z0-9._-]+/g, "_");

function die(msg, code = EXIT.usage) {
  console.error(`route: ${msg}`);
  process.exit(code);
}

function readJson(file, fallback) {
  try {
    return JSON.parse(fs.readFileSync(file, "utf8"));
  } catch (e) {
    if (e.code === "ENOENT") return fallback;
    throw new Error(`${file}: ${e.message}`);
  }
}

function writeAtomic(file, data) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  const tmp = `${file}.${process.pid}.tmp`;
  fs.writeFileSync(tmp, JSON.stringify(data, null, 2) + "\n");
  fs.renameSync(tmp, file);
}

function parseArgs(argv) {
  const args = { _: [] };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (!a.startsWith("--")) {
      args._.push(a);
      continue;
    }
    const key = a.slice(2);
    const next = argv[i + 1];
    if (next === undefined || next.startsWith("--")) args[key] = true;
    else {
      args[key] = next;
      i++;
    }
  }
  return args;
}

/** Glob to RegExp: `**` any depth, `*` one segment, `?` one character. */
function globToRegex(glob) {
  let re = "";
  for (let i = 0; i < glob.length; i++) {
    const c = glob[i];
    if (c === "*" && glob[i + 1] === "*") {
      if (glob[i + 2] === "/") {
        re += "(?:.*/)?";
        i += 2;
      } else {
        re += ".*";
        i += 1;
      }
    } else if (c === "*") re += "[^/]*";
    else if (c === "?") re += "[^/]";
    else re += c.replace(/[.+^${}()|[\]\\]/g, "\\$&");
  }
  return new RegExp(`^${re}$`);
}

const matchesAny = (file, globs) => globs.some((g) => globToRegex(g).test(file));

// ─── routing table and OpenCode providers ──────────────────────────────────

function loadRouting() {
  const r = readJson(ROUTING_FILE, null);
  if (!r) die(`missing ${path.relative(ROOT, ROUTING_FILE)}`);
  return r;
}

function roleOf(routing, name) {
  const role = routing.roles[name];
  if (!role) die(`unknown role "${name}". Roles: ${Object.keys(routing.roles).join(", ")}`);
  return role;
}

/** Strips // and /* *\/ comments and trailing commas from JSONC, leaving strings alone. */
function parseJsonc(text) {
  let out = "";
  let inStr = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (inStr) {
      out += c;
      if (c === "\\") out += text[++i] ?? "";
      else if (c === '"') inStr = false;
    } else if (c === '"') {
      inStr = true;
      out += c;
    } else if (c === "/" && text[i + 1] === "/") {
      while (i < text.length && text[i] !== "\n") i++;
      out += "\n";
    } else if (c === "/" && text[i + 1] === "*") {
      i += 2;
      while (i < text.length && !(text[i] === "*" && text[i + 1] === "/")) i++;
      i++;
    } else out += c;
  }
  return JSON.parse(out.replace(/,(\s*[}\]])/g, "$1"));
}

let providerCache;
function providers() {
  if (providerCache) return providerCache;
  try {
    const cfg = parseJsonc(fs.readFileSync(OPENCODE_CONFIG, "utf8"));
    providerCache = cfg.providers ?? cfg.provider ?? {};
  } catch {
    providerCache = {};
  }
  return providerCache;
}

/** Resolves "{file:~/x}" and "{env:X}" the way OpenCode does. The key never leaves this process. */
function resolveSecret(value) {
  if (typeof value !== "string") return undefined;
  const file = value.match(/^\{file:(.+)\}$/);
  if (file) {
    const p = file[1].replace(/^~(?=\/)/, os.homedir());
    try {
      return fs.readFileSync(p, "utf8").trim();
    } catch {
      return undefined;
    }
  }
  const env = value.match(/^\{env:(.+)\}$/);
  if (env) return process.env[env[1]];
  return value;
}

// ─── health store ───────────────────────────────────────────────────────────

async function withLock(fn) {
  fs.mkdirSync(STATE, { recursive: true });
  const lock = `${HEALTH}.lock`;
  const start = now();
  for (;;) {
    try {
      fs.writeFileSync(lock, String(process.pid), { flag: "wx" });
      break;
    } catch (e) {
      if (e.code !== "EEXIST") throw e;
      try {
        if (now() - fs.statSync(lock).mtimeMs > 30_000) fs.rmSync(lock, { force: true });
      } catch {}
      if (now() - start > 60_000) throw new Error("could not lock model-health.json for 60 s");
      await sleep(100);
    }
  }
  try {
    return await fn();
  } finally {
    fs.rmSync(lock, { force: true });
  }
}

const readHealth = () => readJson(HEALTH, { models: {} });

async function updateModel(id, patch) {
  return withLock(async () => {
    const h = readHealth();
    const m = h.models[id] ?? { state: "up", failures: 0 };
    h.models[id] = typeof patch === "function" ? patch(m) : { ...m, ...patch };
    writeAtomic(HEALTH, h);
    return h.models[id];
  });
}

function cooldownMs(routing, failures) {
  const d = routing.defaults;
  const minutes = Math.min(d.cooldownMinutes * 2 ** Math.max(0, failures - 1), d.maxCooldownMinutes);
  return minutes * 60_000;
}

const markUp = (id, how) =>
  updateModel(id, (m) => ({ ...m, state: "up", failures: 0, until: undefined, reason: undefined, lastOk: iso(now()), lastOkBy: how }));

function markDown(routing, id, reason, resetMs) {
  return updateModel(id, (m) => {
    const failures = (m.failures ?? 0) + 1;
    const wait = resetMs ?? cooldownMs(routing, failures);
    return {
      ...m,
      state: "down",
      failures,
      reason,
      resetFrom: resetMs ? "provider" : "cooldown",
      until: iso(now() + wait),
      lastFail: iso(now()),
    };
  });
}

const markBroken = (id, reason) => updateModel(id, (m) => ({ ...m, state: "broken", reason, lastFail: iso(now()) }));
const markNoTools = (id) => updateModel(id, (m) => ({ ...m, tools: false, lastFail: iso(now()) }));

// ─── probe: one tiny request, only when a reset time has passed ────────────

function probeable(id) {
  const p = providers()[id.split("/")[0]];
  return Boolean(p?.settings?.baseURL ?? p?.options?.baseURL);
}

async function probe(routing, id) {
  const [provider, ...rest] = id.split("/");
  const model = rest.join("/");
  const p = providers()[provider];
  const baseURL = p?.settings?.baseURL ?? p?.options?.baseURL;
  if (!baseURL) return { ok: true, kind: "unprobed" }; // built-in provider (opencode/*): just try it
  const key = resolveSecret(p.settings?.apiKey ?? p.options?.apiKey);
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), routing.defaults.probeTimeoutSeconds * 1000);
  try {
    const res = await fetch(`${baseURL.replace(/\/$/, "")}/chat/completions`, {
      method: "POST",
      signal: ctl.signal,
      headers: { "content-type": "application/json", ...(key ? { authorization: `Bearer ${key}` } : {}) },
      body: JSON.stringify({ model, messages: [{ role: "user", content: "Reply with OK." }], max_tokens: 5 }),
    });
    const body = await res.text();
    if (res.ok) {
      try {
        if (Array.isArray(JSON.parse(body).choices)) return { ok: true, kind: "probe" };
      } catch {}
      return { ok: false, kind: "empty", reason: "probe: 200 without choices" };
    }
    if (res.status === 429) {
      const ra = res.headers.get("retry-after");
      const resetMs = ra ? (/^\d+$/.test(ra) ? Number(ra) * 1000 : Date.parse(ra) - now()) : parseReset(body);
      return { ok: false, kind: "rate_limited", reason: "probe: 429", resetMs: resetMs > 0 ? resetMs : undefined };
    }
    if ([401, 403, 404].includes(res.status)) return { ok: false, kind: "broken", reason: `probe: ${res.status} ${body.slice(0, 120)}` };
    return { ok: false, kind: "error", reason: `probe: ${res.status}` };
  } catch (e) {
    return { ok: false, kind: "error", reason: `probe: ${e.name === "AbortError" ? "timeout" : e.message}` };
  } finally {
    clearTimeout(timer);
  }
}

/** First healthy model in the role's row, skipping `exclude`. Probes models whose reset time has passed. */
async function pick(routing, role, exclude = new Set(), quiet = false) {
  const say = (s) => quiet || console.error(s);
  for (const id of role.models) {
    if (exclude.has(id)) continue;
    const m = readHealth().models[id];
    if (role.edits && m?.tools === false) continue;
    if (m?.state === "broken") continue;
    if (m?.state === "down" && Date.parse(m.until) > now()) continue;
    const fresh = m?.lastOk && now() - Date.parse(m.lastOk) < routing.defaults.preflightMinutes * 60_000;
    if ((!m || m.state === "up") && (fresh || !probeable(id))) return id;
    say(m?.state === "down" ? `route: ${id} was down until ${m.until}; probing` : `route: ${id}: pre-flight probe`);
    const p = await probe(routing, id);
    if (p.ok) {
      if (p.kind === "probe") await markUp(id, "probe");
      say(`route: ${id} is back${p.kind === "unprobed" ? " (no probe possible, trying it)" : ""}`);
      return id;
    }
    if (p.kind === "broken") await markBroken(id, p.reason);
    else await markDown(routing, id, p.reason, p.resetMs);
    say(`route: ${id} still down (${p.reason})`);
  }
  return null;
}

// ─── reading what a run did ────────────────────────────────────────────────

/** Map of every changed or untracked path (outside .factory/) to a hash of its content. */
function snapshot() {
  const r = spawnSync("git", ["status", "--porcelain=v1", "-z", "--untracked-files=all"], { cwd: ROOT, encoding: "utf8" });
  const map = new Map();
  const parts = r.stdout.split("\0").filter(Boolean);
  for (let i = 0; i < parts.length; i++) {
    const status = parts[i].slice(0, 2);
    const file = parts[i].slice(3);
    if (status.startsWith("R") || status.startsWith("C")) i++; // skip the rename's source path
    if (file.startsWith(".factory/")) continue;
    let hash = "deleted";
    try {
      hash = crypto.createHash("sha1").update(fs.readFileSync(path.join(ROOT, file))).digest("hex");
    } catch {}
    map.set(file, hash);
  }
  return map;
}

const changedSince = (before, after) =>
  [...new Set([...before.keys(), ...after.keys()])].filter((f) => before.get(f) !== after.get(f)).sort();

const UNIT_MS = { ms: 1, s: 1000, m: 60_000, h: 3_600_000 };
function unitMs(u) {
  u = u.toLowerCase();
  if (u.startsWith("ms") || u.startsWith("milli")) return UNIT_MS.ms;
  if (u.startsWith("h")) return UNIT_MS.h;
  if (u.startsWith("m")) return UNIT_MS.m;
  return UNIT_MS.s;
}

/** Reset time from an error text, in ms from now, or undefined. */
function parseReset(text) {
  let m = text.match(/retry[-_ ]after["':\s]+(\d+(?:\.\d+)?)/i);
  if (m) return Number(m[1]) * 1000;
  m = text.match(/(?:try again|retry|resets?|available again|wait)\s+(?:of\s+|in\s+)?(?:about\s+|~\s*)?(\d+(?:\.\d+)?)\s*(ms|milliseconds?|s|secs?|seconds?|m|mins?|minutes?|h|hrs?|hours?)\b/i);
  if (m) return Number(m[1]) * unitMs(m[2]);
  m = text.match(/resets?(?:\s+at)?[:\s]+(\d{4}-\d{2}-\d{2}T[\d:.]+(?:Z|[+-]\d{2}:?\d{2})?)/i);
  if (m && Date.parse(m[1]) > now()) return Date.parse(m[1]) - now();
  m = text.match(/x-ratelimit-reset[-a-z]*["':\s]+(\d{10})\b/i);
  if (m && Number(m[1]) * 1000 > now()) return Number(m[1]) * 1000 - now();
  return undefined;
}

const RATE = /\b429\b|rate[ _-]?limit|too many requests|quota|usage (?:cap|limit)|limit (?:reached|exceeded)|insufficient[_ ](?:credits|balance)|daily (?:allowance|limit)/i;
const NO_TOOLS = /(?:does not|doesn't) support (?:tools|tool calls|function calling)|tool[_ ]?(?:use|calls?) (?:is |are )?not supported/i;
const STALL = -2;
const CLI = /Expected a string starting with|unknown (?:flag|option|command)|spawn failed: .*ENOENT/i;
const BROKEN = /\b(?:401|403)\b|unauthori[sz]ed|forbidden|invalid[_ ]api[_ ]key|model[_ ]not[_ ]found|unknown model|no such model|not a valid model/i;

function classify({ code, tail, changed, role }) {
  const answered = role.edits ? changed.length > 0 : tail.trim().length >= 40;
  if (code === 0 && answered) return { kind: "ok" };
  if (CLI.test(tail)) return { kind: "cli" };
  if ((code === 124 || code === 137 || code === STALL) && changed.length > 0) return { kind: "partial" };
  if (code === 124 || code === 137 || code === STALL) return { kind: code === STALL ? "stall" : "timeout", transient: true, diagnose: true };
  if (RATE.test(tail)) return { kind: "rate_limited", resetMs: parseReset(tail) };
  if (NO_TOOLS.test(tail)) return { kind: "no_tools" };
  if (BROKEN.test(tail)) return { kind: "broken" };
  if (code === 0) return { kind: role.edits ? "no_changes" : "empty", transient: true };
  return { kind: "error", transient: true };
}

// ─── one OpenCode run ───────────────────────────────────────────────────────

function runOnce({ model, session, title, message, timeoutSec, stallSec, logFile }) {
  return new Promise((resolve) => {
    fs.mkdirSync(path.dirname(logFile), { recursive: true });
    const log = fs.openSync(logFile, "w");
    const args = ["--kill-after=30", String(timeoutSec), "opencode", "run", "--auto", "-m", model, "--session", session, "--title", title];
    let tmpBrief;
    if (Buffer.byteLength(message) > 100_000) {
      tmpBrief = path.join(STATE, "tmp", `${session}.md`);
      fs.mkdirSync(path.dirname(tmpBrief), { recursive: true });
      fs.writeFileSync(tmpBrief, message);
      args.push("--file", tmpBrief, "Your task brief is the attached file. Follow it exactly.");
    } else args.push(message);
    const child = spawn("timeout", args, { cwd: ROOT, stdio: ["ignore", "pipe", "pipe"] });
    let tail = "";
    let lastActivity = now();
    let stalled = false;
    const keep = (buf) => {
      fs.writeSync(log, buf);
      tail = (tail + buf.toString()).slice(-8000);
      lastActivity = now();
    };
    // Stall watchdog: no output and no file change for stallSec means the run is stuck
    // (OpenCode retries a 429 silently, forever). Kill it early and let the caller diagnose.
    let seen = JSON.stringify([...snapshot()]);
    const watchdog = setInterval(() => {
      const current = JSON.stringify([...snapshot()]);
      if (current !== seen) {
        seen = current;
        lastActivity = now();
      }
      if (now() - lastActivity > stallSec * 1000) {
        stalled = true;
        child.kill("SIGTERM");
      }
    }, 30_000);
    child.stdout.on("data", keep);
    child.stderr.on("data", keep);
    child.on("close", (code, signal) => {
      clearInterval(watchdog);
      fs.closeSync(log);
      if (tmpBrief) fs.rmSync(tmpBrief, { force: true });
      resolve({ code: stalled ? STALL : code ?? (signal ? 137 : 1), tail });
    });
    child.on("error", (e) => {
      clearInterval(watchdog);
      fs.closeSync(log);
      resolve({ code: 127, tail: `spawn failed: ${e.message}` });
    });
  });
}

// ─── task records ──────────────────────────────────────────────────────────

const taskFile = (task) => path.join(TASKS, `${slug(task)}.json`);
const saveTask = (rec) => writeAtomic(taskFile(rec.task), rec);

function pidAlive(pid) {
  try {
    process.kill(pid, 0);
    return true;
  } catch {
    return false;
  }
}

function printSummary(rec) {
  const lines = [
    `task: ${rec.task}  role: ${rec.role}  status: ${rec.status}`,
    `model: ${rec.model ?? "none"}  attempts: ${rec.attempts.map((a) => `${a.model}#${a.n}=${a.kind}`).join(", ") || "none"}`,
    `changed: ${rec.changed.length ? rec.changed.join(", ") : "nothing"}`,
  ];
  if (rec.outOfScope?.length) lines.push(`OUT OF SCOPE: ${rec.outOfScope.join(", ")}`);
  if (rec.claudeOnly?.length) lines.push(`CLAUDE-ONLY FILES TOUCHED: ${rec.claudeOnly.join(", ")}`);
  if (rec.handoff) lines.push(`partial work from ${rec.handoff.model} was handed to the next model`);
  if (rec.note) lines.push(rec.note);
  lines.push(`logs: ${path.relative(ROOT, path.join(LOGS, slug(rec.task)))}/`);
  console.log(lines.join("\n"));
}

function finish(rec, status, extra = {}) {
  Object.assign(rec, { status, endedAt: iso(now()), exitCode: EXIT[status] }, extra);
  saveTask(rec);
  printSummary(rec);
  process.exit(EXIT[status]);
}

const SECRET = /-----BEGIN [A-Z ]*PRIVATE KEY-----|\bsk-[A-Za-z0-9_-]{20,}|\bAKIA[0-9A-Z]{16}\b|\bghp_[A-Za-z0-9]{30,}|\bxox[abp]-[A-Za-z0-9-]{10,}|\bsk_live_[A-Za-z0-9]{10,}/;

function handoffNote(handoff) {
  return [
    "NOTE FROM THE ORCHESTRATOR: a previous worker stopped partway through this same task.",
    `It left uncommitted changes in: ${handoff.files.join(", ")}.`,
    "Read those files first. Keep what is correct, fix or finish what is not, and remove anything outside the brief.",
    "",
  ].join("\n");
}

function retryNote(kind) {
  return `NOTE FROM THE ORCHESTRATOR: your previous attempt at this task ended early (${kind}). Check the files you already changed, then finish the task below.\n\n`;
}

/** The retry-and-fallback loop. Shared by `run` and `continue`. */
async function work(routing, role, rec, brief, { models, firstHandoff }) {
  const d = routing.defaults;
  const attempted = new Set();
  const taskStart = snapshot();
  let handoff = firstHandoff;
  for (;;) {
    const model = models ? models.find((m) => !attempted.has(m)) : await pick(routing, role, attempted);
    if (!model) {
      rec.changed = changedSince(taskStart, snapshot());
      return "exhausted";
    }
    attempted.add(model);
    rec.model = model;
    const session = rec.sessionFor?.[model] ?? `ses_${slug(rec.task)}_${slug(model).replace(/[/.]/g, "-")}`;
    rec.sessionFor = { ...rec.sessionFor, [model]: session };
    saveTask(rec);

    let last;
    for (let n = 1; n <= 1 + d.retries; n++) {
      const before = snapshot();
      const message = (n > 1 ? retryNote(last.kind) : "") + (handoff ? handoffNote(handoff) : "") + brief;
      const logFile = path.join(LOGS, slug(rec.task), `${String(rec.attempts.length + 1).padStart(2, "0")}-${slug(model)}.log`);
      console.error(`route: ${rec.task}: ${model} attempt ${n}`);
      const { code, tail } = await runOnce({ model, session, title: rec.task, message, timeoutSec: d.timeoutSeconds, stallSec: d.stallSeconds, logFile });
      const changed = changedSince(before, snapshot());
      last = classify({ code, tail, changed, role });
      if (last.diagnose && probeable(model)) {
        // A silent run: ask the provider directly why (OpenCode hides 429s and 5xx behind its own retries).
        const p = await probe(routing, model);
        if (p.kind === "rate_limited") last = { kind: "rate_limited", resetMs: p.resetMs, via: "probe" };
        else if (p.kind === "broken") last = { kind: "broken", via: "probe" };
        else if (!p.ok) last = { kind: "provider_down", reason: p.reason };
      }
      rec.attempts.push({ model, n, kind: last.kind, code, at: iso(now()) });
      saveTask(rec);

      if (last.kind === "cli") {
        rec.note = `OpenCode refused the command line, so no model was at fault and none was marked down: ${tail.trim().split("\n").slice(-3).join(" ")}`;
        return "cli";
      }
      if (last.kind === "provider_down") {
        await markDown(routing, model, last.reason);
        console.error(`route: ${model} provider is down (${last.reason}); next model`);
        break;
      }

      if (last.kind === "ok") {
        await markUp(model, "run");
        rec.changed = changedSince(taskStart, snapshot());
        return "ok";
      }
      if (last.kind === "partial") {
        rec.changed = changedSince(taskStart, snapshot());
        rec.note = "the run timed out after changing files; it may have finished and then hung. Verify before calling it failed.";
        return "partial";
      }
      if (last.kind === "rate_limited") {
        const h = await markDown(routing, model, "rate limited", last.resetMs);
        console.error(`route: ${model} rate limited until ${h.until}`);
        break;
      }
      if (last.kind === "broken") {
        await markBroken(model, tail.slice(-200).trim());
        console.error(`route: ${model} marked broken (auth or unknown model); fix the config and run: route.mjs reset ${model}`);
        break;
      }
      if (last.kind === "no_tools") {
        await markNoTools(model);
        break;
      }
      if (n <= d.retries) {
        const wait = d.backoffSeconds[n - 1] ?? d.backoffSeconds.at(-1);
        console.error(`route: ${model} ${last.kind}; retry in ${wait} s`);
        await sleep(wait * 1000);
      } else {
        await markDown(routing, model, `${last.kind} after ${1 + d.retries} attempts`);
      }
    }
    const partial = changedSince(taskStart, snapshot());
    if (partial.length) {
      handoff = { model, files: partial };
      rec.handoff = handoff;
    }
  }
}

function scopeCheck(routing, rec) {
  rec.outOfScope = rec.allow.length ? rec.changed.filter((f) => !matchesAny(f, rec.allow)) : [];
  rec.claudeOnly = rec.changed.filter((f) => matchesAny(f, routing.claudeOnly));
  return rec.outOfScope.length || rec.claudeOnly.length;
}

function detach(argv) {
  const out = path.join(STATE, "tmp", `detached-${process.pid}-${now()}.log`);
  fs.mkdirSync(path.dirname(out), { recursive: true });
  const fd = fs.openSync(out, "w");
  const child = spawn(process.execPath, [fileURLToPath(import.meta.url), ...argv.filter((a) => a !== "--detach")], {
    cwd: ROOT,
    detached: true,
    stdio: ["ignore", fd, fd],
  });
  child.unref();
  console.log(`started in the background (pid ${child.pid}). Follow it with: node factory/route.mjs wait --task <task>`);
  process.exit(0);
}

// ─── commands ───────────────────────────────────────────────────────────────

async function cmdRun(args, argv) {
  const routing = loadRouting();
  if (!args.role || !args.task || !args.brief) die("run needs --role, --task and --brief");
  const role = roleOf(routing, args.role);
  const brief = fs.readFileSync(path.resolve(ROOT, args.brief), "utf8");
  if (SECRET.test(brief)) die("the brief contains something that looks like a key or token. Free providers may keep what they receive: remove it.");
  const allow = typeof args.allow === "string" ? args.allow.split(",").map((s) => s.trim()).filter(Boolean) : [];
  const exactClaudeOnly = allow.filter((a) => !/[*?]/.test(a) && matchesAny(a, routing.claudeOnly));
  if (exactClaudeOnly.length) die(`these files are Claude-only and can't go to a free model: ${exactClaudeOnly.join(", ")}`);
  const prev = readJson(taskFile(args.task), null);
  if (prev?.status === "running" && pidAlive(prev.pid)) die(`task ${args.task} is already running (pid ${prev.pid})`);
  if (args.detach) detach(argv);

  const rec = { task: args.task, role: args.role, status: "running", pid: process.pid, brief: args.brief, allow, attempts: [], changed: [], startedAt: iso(now()) };
  saveTask(rec);
  const status = await work(routing, role, rec, brief, {});
  if (status === "cli") finish(rec, "usage");
  if (status === "exhausted") {
    finish(rec, "exhausted", { note: `every model in the ${args.role} row failed. Give the task to the Claude fallback: ${role.lastResort}.` });
  }
  if (status === "ok" && scopeCheck(routing, rec)) finish(rec, "scope");
  scopeCheck(routing, rec);
  finish(rec, status);
}

async function cmdContinue(args, argv) {
  const routing = loadRouting();
  if (!args.task || !args["message-file"]) die("continue needs --task and --message-file");
  const rec = readJson(taskFile(args.task), null);
  if (!rec) die(`no task record for ${args.task}`);
  if (rec.status === "running" && pidAlive(rec.pid)) die(`task ${args.task} is still running`);
  const role = roleOf(routing, rec.role);
  const message = fs.readFileSync(path.resolve(ROOT, args["message-file"]), "utf8");
  if (SECRET.test(message)) die("the message contains something that looks like a key or token.");
  if (args.detach) detach(argv);

  Object.assign(rec, { status: "running", pid: process.pid, note: undefined, handoff: undefined, outOfScope: [], claudeOnly: [] });
  saveTask(rec);
  // Same model and session first, so the worker keeps its context; the rest of the row after it.
  const models = [rec.model, ...role.models.filter((m) => m !== rec.model)];
  const healthy = [];
  for (const m of models) {
    const h = readHealth().models[m];
    if (m === rec.model || !h || h.state === "up" || (h.state === "down" && Date.parse(h.until) <= now())) healthy.push(m);
  }
  const brief = `${message}\n\n(Original brief, for reference: ${rec.brief})`;
  const status = await work(routing, role, rec, brief, { models: healthy });
  if (status === "cli") finish(rec, "usage");
  if (status === "exhausted") finish(rec, "exhausted", { note: `the correction failed on every model. Claude fallback: ${role.lastResort}.` });
  if (status === "ok" && scopeCheck(routing, rec)) finish(rec, "scope");
  scopeCheck(routing, rec);
  finish(rec, status);
}

async function cmdWait(args) {
  if (!args.task) die("wait needs --task");
  const limit = Number(args.timeout ?? 540) * 1000;
  const start = now();
  for (;;) {
    const rec = readJson(taskFile(args.task), null);
    if (rec && rec.status !== "running") {
      printSummary(rec);
      process.exit(rec.exitCode ?? EXIT.usage);
    }
    if (rec && !pidAlive(rec.pid)) {
      rec.status = "crashed";
      rec.exitCode = EXIT.crashed;
      saveTask(rec);
      printSummary(rec);
      process.exit(EXIT.crashed);
    }
    if (now() - start > limit) {
      const last = rec?.attempts.at(-1);
      console.log(`still running: ${rec?.model ?? "starting"}${last ? `, last attempt ${last.model}#${last.n}=${last.kind}` : ""}. Run wait again.`);
      process.exit(EXIT.running);
    }
    await sleep(5000);
  }
}

async function cmdPick(args) {
  const routing = loadRouting();
  if (!args.role) die("pick needs --role");
  const model = await pick(routing, roleOf(routing, args.role));
  console.log(model ?? `none: every model in the row is down. Claude fallback: ${routing.roles[args.role].lastResort}`);
  process.exit(model ? 0 : EXIT.exhausted);
}

function cmdStatus() {
  const routing = loadRouting();
  const h = readHealth().models;
  const all = [...new Set(Object.values(routing.roles).flatMap((r) => r.models))];
  const rows = all.map((id) => {
    const m = h[id];
    const state = !m ? "unknown" : m.state === "down" && Date.parse(m.until) <= now() ? "reset passed" : m.state;
    const until = m?.state === "down" ? m.until.replace("T", " ").slice(0, 16) : "";
    return [id, state, until, m?.failures ?? 0, m?.tools === false ? "no" : "", (m?.reason ?? "").slice(0, 50)];
  });
  const head = ["model", "state", "down until (UTC)", "fails", "tools", "reason"];
  const width = head.map((_, i) => Math.max(head[i].length, ...rows.map((r) => String(r[i]).length)));
  for (const r of [head, ...rows]) console.log(r.map((c, i) => String(c).padEnd(width[i])).join("  "));
}

async function cmdWatch(args) {
  const routing = loadRouting();
  const interval = Number(args.interval ?? 600) * 1000;
  for (;;) {
    const h = readHealth().models;
    for (const [id, m] of Object.entries(h)) {
      if (m.state !== "down" || Date.parse(m.until) > now()) continue;
      const p = await probe(routing, id);
      if (p.ok && p.kind === "probe") {
        await markUp(id, "watch");
        console.log(`UP: ${id} is answering again`);
      } else if (p.kind === "broken") await markBroken(id, p.reason);
      else if (!p.ok) await markDown(routing, id, p.reason, p.resetMs);
    }
    if (args.once) return;
    await sleep(interval);
  }
}

async function cmdReset(args) {
  const id = args._[1];
  if (!id) die("reset needs a model id");
  await markUp(id, "manual");
  await updateModel(id, (m) => ({ ...m, tools: undefined, reason: undefined }));
  console.log(`${id} marked up`);
}

const argv = process.argv.slice(2);
const args = parseArgs(argv);
const commands = { run: cmdRun, continue: cmdContinue, wait: cmdWait, pick: cmdPick, status: cmdStatus, watch: cmdWatch, reset: cmdReset };
const cmd = commands[args._[0]];
if (!cmd) die(`usage: route.mjs <${Object.keys(commands).join("|")}> ... (see the header of factory/route.mjs)`);
await cmd(args, argv);
