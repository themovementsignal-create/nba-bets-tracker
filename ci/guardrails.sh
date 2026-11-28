#!/usr/bin/env bash
# Fast, deterministic checks for the rules in CLAUDE.md that protect your data and the app's
# identity. Runs first in CI (build.yml) and takes about a second; run it locally with
#   bash ci/guardrails.sh
set -u
cd "$(dirname "$0")/.."
fail=0
bad() { echo "::error::$1"; fail=1; }

# 1. Never wipe the database on upgrade.
if grep -rnE 'fallbackToDestructiveMigration[A-Za-z]*[[:space:]]*\(' app/src; then
  bad "fallbackToDestructiveMigration is used. Write a migration instead (see CLAUDE.md)."
fi

# 2. The package name is permanent.
for key in namespace applicationId; do
  grep -qE "^[[:space:]]*$key = \"com\.muir\.bear\"" app/build.gradle.kts || bad "$key in app/build.gradle.kts must stay \"com.muir.bear\"."
done

# 3. Every database version has its schema JSON committed and a MigrationTest case.
db=app/src/main/java/com/muir/bear/data/AppDatabase.kt
version=$(grep -oE '^[[:space:]]*version = [0-9]+' "$db" | grep -oE '[0-9]+' | head -1)
if [ -z "$version" ]; then
  bad "Couldn't read the database version from $db."
else
  schema="app/schemas/com.muir.bear.data.AppDatabase/$version.json"
  git ls-files --error-unmatch "$schema" >/dev/null 2>&1 || bad "Database is v$version but $schema isn't committed. Build locally (it's generated) and commit it."
  if [ "$version" -gt 1 ]; then
    grep -q "fun upgradeFromV$((version - 1))" app/src/androidTest/java/com/muir/bear/MigrationTest.kt \
      || bad "Database is v$version but MigrationTest has no upgradeFromV$((version - 1))… case."
  fi
  for ((v = 1; v < version; v++)); do
    grep -q "AutoMigration(from = $v, to = $((v + 1)))\|Migration($v, $((v + 1)))" "$db" || bad "No migration from v$v to v$((v + 1)) in $db."
  done
fi

# 4. No signing material, env files or machine paths in git.
tracked=$(git ls-files | grep -E '\.(jks|keystore|p12)$|(^|/)\.env(\.|$)|(^|/)local\.properties$' || true)
[ -z "$tracked" ] || bad "These must not be committed: $tracked"

[ "$fail" = 0 ] && echo "Guardrails OK (database v${version:-?})."
exit "$fail"
