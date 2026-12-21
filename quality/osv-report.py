"""Compares OSV results with the baseline of known findings.
Exit 1 when a vulnerability is not in the baseline. Known ones are always listed: a baseline is debt, not approval.
Refresh on purpose: python3 -I quality/osv-report.py .factory/quality/osv.json quality/osv-baseline.json --write"""
import json, sys
data, base_path = json.load(open(sys.argv[1])), sys.argv[2]
now = {}
for res in data.get("results") or []:
    for pkg in res["packages"]:
        for g in pkg.get("groups", []):
            name = pkg["package"]["name"]
            now[f"{name} {g['ids'][0]}"] = {"version": pkg["package"]["version"], "cvss": float(g.get("max_severity") or 0)}
if "--write" in sys.argv:
    json.dump(dict(sorted(now.items())), open(base_path, "w"), indent=2); print(f"baseline: {len(now)}"); sys.exit(0)
base = json.load(open(base_path))
new = {k: v for k, v in now.items() if k not in base}
for k, v in sorted(new.items(), key=lambda i: -i[1]["cvss"]):
    print(f"NEW cvss={v['cvss']} {k} ({v['version']})")
known = [v["cvss"] for k, v in now.items() if k in base]
if known: print(f"known, still to fix: {len(known)} (highest cvss {max(known)}); see quality/osv-baseline.json")
sys.exit(1 if new else 0)
