#!/usr/bin/env bash
# Only retry explicit Maven HTTP 429 failures, never test/assertion or compiler failures.
set -uo pipefail
log=$(mktemp)
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3; do
  ./gradlew -p crimson "$@" --no-daemon 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  if [ "$status" -eq 0 ]; then exit 0; fi
  if [ "$attempt" -eq 3 ] || grep -Eq 'There were failing tests|Tests on .* failed|Compilation error' "$log" || ! grep -q 'Received status code 429' "$log"; then exit "$status"; fi
  echo "Maven returned HTTP 429; retrying dependency resolution (attempt $((attempt + 1))/3)." >&2
  sleep $((attempt * 20))
done
