#!/usr/bin/env bash
# Tests the commit hook in a throwaway repository, with a fake scanner. Takes seconds, needs no Docker.
set -euo pipefail
src="$(cd "$(dirname "$0")/.." && pwd)"
t=$(mktemp -d); trap 'rm -rf "$t"' EXIT; cd "$t"
git init -q .; git config user.name test; git config user.email test@example.com
mkdir -p scripts/hooks services/a-service services/b-service
cp "$src/scripts/stamp.sh" scripts/; cp "$src/scripts/hooks/pre-commit" scripts/hooks/
# The fake scanner fails when the content being committed holds the word BAD
printf '#!/usr/bin/env bash\ncd "$(dirname "$0")/.."\n! grep -rq BAD services\n' > scripts/quality.sh; chmod +x scripts/quality.sh
echo '.factory/' > .gitignore
touch pom.xml services/{a,b}-service/pom.xml; echo one > services/a-service/A.java; echo one > services/b-service/B.java
git add -A; git commit -qm base
git config core.hooksPath scripts/hooks

fail=0
try() {   # allowed|blocked  human|agent  name
  local got=allowed
  if [[ $2 == agent ]]; then CLAUDECODE=1 git commit -qm x >/dev/null 2>&1 || got=blocked
  else env -u CLAUDECODE git commit -qm x >/dev/null 2>&1 || got=blocked; fi
  if [[ $got == "$1" ]]; then echo "ok   $3"; else echo "FAIL $3 (was $got)"; fail=1; fi
}
passed() { ( source scripts/stamp.sh; stamp_begin "$@"; stamp_pass check; stamp_pass sonar ); }
a=services/a-service/A.java

echo two > $a; git add $a;                     try allowed human "a person commits clean code without a full check"
echo BAD > $a; git add $a;                     try blocked human "a finding blocks a person"
echo fine > $a;                                try blocked human "the staged content is scanned, not the fixed working copy"
git add $a;                                    try blocked agent "an agent without a full check"
( source scripts/stamp.sh; stamp_begin services/a-service; stamp_pass check )
                                               try blocked agent "an agent without the SonarQube gate"
passed services/a-service;                     try allowed agent "an agent after both checks"
echo three > $a; passed services/a-service; echo four > $a; git add $a
                                               try blocked agent "code changed after the check"
passed services/a-service; echo new > services/a-service/New.java; passed services/a-service
                                               try blocked agent "a checked file left out of the commit"
git add services/a-service;                    try allowed agent "the same commit with the file included"
echo '<x/>' > pom.xml; passed services/a-service; git add pom.xml
                                               try blocked agent "the root pom needs every module checked"
passed services/a-service services/b-service;  try allowed agent "the root pom with every module checked"
echo note > README.md; git add README.md;      try allowed agent "a docs-only commit"
exit $fail
