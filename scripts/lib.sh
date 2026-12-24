# Shared by check.sh, quality.sh, sonar.sh and dast.sh. Source it from the repo root.

# The project targets Java 25; the shell's default JDK may be older.
java_major() { "$1/bin/java" -version 2>&1 | sed -nE '1s/.*version "([0-9]+).*/\1/p'; }
use_jdk25() {
  if [[ -z "${JAVA_HOME:-}" || "$(java_major "$JAVA_HOME")" -lt 25 ]]; then
    for jdk in "$HOME"/.sdkman/candidates/java/25* /usr/lib/jvm/java-25*; do
      [[ -x "$jdk/bin/javac" ]] && { export JAVA_HOME="$jdk"; return; }
    done
    echo "no JDK 25 found; set JAVA_HOME" >&2; return 1
  fi
}

resolve_module() {   # clinical-service -> services/clinical-service
  local dir
  for dir in "services/$1" "platform/$1" "$1"; do
    [[ -f "$dir/pom.xml" ]] && { echo "$dir"; return; }
  done
  echo "no module named '$1'" >&2; return 4
}

# GitHub's main first: a local main that wasn't pulled makes merged files look new.
base_ref() { git merge-base HEAD origin/main 2>/dev/null || git merge-base HEAD main; }

changed_modules() {  # committed on this branch, staged, unstaged and new files
  { git diff --name-only "$(base_ref)"; git ls-files --others --exclude-standard; } |
    grep -Eo '^(services|platform)/[^/]+' | sort -u |
    while read -r dir; do [[ -f "$dir/pom.xml" ]] && echo "$dir"; done
}

# Maven keeps the finished jar of a service when only a library of ours was built anew, and that jar holds the old one.
# So before packaging, the old jars of these modules go.
forget_jars() { local dir; for dir in "$@"; do rm -f "$dir"/target/*.jar; done; }

# Workers share target/, so one Maven run at a time. Held until the calling (sub)shell exits.
maven_lock() {
  [[ -n "${HP_LOCK_HELD:-}" ]] && return
  mkdir -p .factory; exec 9>.factory/check.lock
  flock -n 9 || { echo "another Maven check is running; waiting" >&2; flock 9; }
  export HP_LOCK_HELD=1
}
