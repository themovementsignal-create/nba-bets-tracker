#!/usr/bin/env bash
# PreToolUse hook: blocks edits that would break CLAUDE.md's data-safety rules before they happen.
# Exit code 2 = refuse the tool call and show the reason to Claude.
input=$(cat)
path=$(printf '%s' "$input" | jq -r '.tool_input.file_path // ""')
text=$(printf '%s' "$input" | jq -r '[.tool_input.content, .tool_input.new_string, (.tool_input.edits // [] | .[].new_string)] | map(select(. != null)) | join("\n")')

case "$path" in
  *.jks|*.keystore|*.p12|*/.env|*/.env.*)
    echo "Blocked: $path is signing or secret material. Signing comes only from CI secrets (CLAUDE.md)." >&2; exit 2 ;;
esac
if printf '%s' "$text" | grep -qE 'fallbackToDestructiveMigration[A-Za-z]*[[:space:]]*\('; then
  echo "Blocked: fallbackToDestructiveMigration wipes the user's data. Add a migration and a MigrationTest case instead." >&2; exit 2
fi
if [[ "$path" == */app/build.gradle.kts ]] && printf '%s' "$text" | grep -qE '(applicationId|namespace) = "' \
   && ! printf '%s' "$text" | grep -qE '(applicationId|namespace) = "com\.muir\.bear"'; then
  echo "Blocked: the package name com.muir.bear is permanent (CLAUDE.md)." >&2; exit 2
fi
exit 0
