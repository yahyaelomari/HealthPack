#!/usr/bin/env bash
# The Semgrep MCP server Claude Code starts (see .mcp.json): agents try a rule or pattern on code.
# Only semgrep_scan_with_custom_rule is useful: semgrep_scan refuses to run with metrics off, and we keep
# them off. For a normal scan use scripts/quality.sh --fast, which also decides pass or fail.
set -euo pipefail
cd "$(dirname "$0")/.."
source quality/images.env
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
exec docker run -i --rm --init -e SEMGREP_SEND_METRICS=off -v "$PWD:$PWD:ro" -w "$PWD" "$SEMGREP_IMAGE" semgrep mcp
