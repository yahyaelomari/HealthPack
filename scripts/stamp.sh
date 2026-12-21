# Remembers which exact code passed a check, so the commit hook can tell if it changed since.
# Source it from the repo root. Stamps live in .factory/stamps/<kind>/<module>.

# Hash of a module's files plus the root pom and platform/ (every service builds against it). "index" is what is being committed; "tree" is the
# working tree, untracked files included. .gitkeep files don't affect a build, so they don't count.
module_state() {   # tree|index  services/x
  local idx rc=0 extra=(pom.xml)
  [[ -d platform ]] && extra+=(platform)
  if [[ $1 == tree ]]; then
    idx=$(mktemp -u "${TMPDIR:-/tmp}/hp-index.XXXXXX")
    GIT_INDEX_FILE="$idx" git read-tree HEAD &&
      GIT_INDEX_FILE="$idx" git add -A -- "$2" "${extra[@]}" &&
      GIT_INDEX_FILE="$idx" module_state index "$2" || rc=1
    rm -f "$idx"; return $rc
  fi
  git ls-files -s -- "$2" "${extra[@]}" | grep -v '/\.gitkeep$' | sha256sum | cut -d' ' -f1
}

all_modules() { local p; for p in services/*/pom.xml platform/*/pom.xml; do [[ -f "$p" ]] && dirname "$p"; done; return 0; }

# Take the state before the check and stamp after it: an edit made during the check then doesn't count.
stamp_begin() { local m; declare -gA STAMP_STATE=(); for m in "$@"; do STAMP_STATE[$m]=$(module_state tree "$m"); done; }
stamp_pass() {     # check|sonar
  local m; mkdir -p ".factory/stamps/$1"
  for m in "${!STAMP_STATE[@]}"; do echo "${STAMP_STATE[$m]}" > ".factory/stamps/$1/${m##*/}"; done
}
stamp_ok() {       # check|sonar  services/x : does the code being committed match what passed?
  local f=".factory/stamps/$1/${2##*/}"
  [[ -f "$f" && "$(cat "$f")" == "$(module_state index "$2")" ]]
}
