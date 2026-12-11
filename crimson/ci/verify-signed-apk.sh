#!/usr/bin/env bash
# Verify a Crimson APK without displaying the pinned certificate digest.
set -euo pipefail
set +x

fail() {
  local message=$1
  local status=${2:-1}
  echo "$message" >&2
  if [ "${GITHUB_ACTIONS:-}" = "true" ]; then
    echo "::error title=Signed APK verification::$message"
  fi
  exit "$status"
}

if [ "$#" -ne 1 ]; then
  fail "Usage: CRIMSON_SIGNING_CERT_SHA256=<digest> $0 <signed.apk>" 2
fi

apk=$1
expected_application_id=${CRIMSON_EXPECTED_APPLICATION_ID:-com.crimsonlibrary.app}
expected_certificate=${CRIMSON_SIGNING_CERT_SHA256:-}

if [ ! -f "$apk" ]; then
  fail "Signed APK does not exist." 2
fi
if [ -z "$expected_certificate" ]; then
  fail "CRIMSON_SIGNING_CERT_SHA256 is required." 2
fi

find_build_tool() {
  local requested=$1
  local override=$2
  local candidate
  if [ -n "$override" ]; then
    [ -x "$override" ] || { echo "$requested override is not executable." >&2; return 1; }
    printf '%s\n' "$override"
    return
  fi
  if command -v "$requested" >/dev/null 2>&1; then
    command -v "$requested"
    return
  fi
  if [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME/build-tools" ]; then
    candidate=$(find "$ANDROID_HOME/build-tools" -mindepth 2 -maxdepth 2 -type f -name "$requested" -perm -u+x -print | sort -V | tail -1)
    if [ -n "$candidate" ]; then
      printf '%s\n' "$candidate"
      return
    fi
  fi
  echo "Unable to locate Android build tool: $requested" >&2
  return 1
}

normalize_digest() {
  printf '%s' "$1" | tr -d '[:space:]:' | tr '[:upper:]' '[:lower:]'
}

apksigner=$(find_build_tool apksigner "${APKSIGNER_BIN:-}")
aapt=$(find_build_tool aapt "${AAPT_BIN:-}")
expected_certificate=$(normalize_digest "$expected_certificate")
if ! [[ "$expected_certificate" =~ ^[0-9a-f]{64}$ ]]; then
  fail "The pinned signing certificate digest must contain exactly 64 hexadecimal characters." 2
fi

# Signature verification output and certificate details remain captured; only a generic
# success result reaches logs. The digest is public information, but avoiding log output
# prevents accidental handling mistakes alongside the signing secrets.
if ! "$apksigner" verify --verbose "$apk" >/dev/null; then
  fail "Android apksigner rejected the APK signature."
fi
if ! certificate_report=$("$apksigner" verify --print-certs "$apk"); then
  fail "Android apksigner could not read the signing certificate."
fi
actual_certificate=$(printf '%s\n' "$certificate_report" |
  sed -nE 's/^[[:space:]]*Signer #[0-9]+ certificate SHA-256 digest:[[:space:]]*([0-9A-Fa-f:]+)[[:space:]]*$/\1/p' | head -1)
unset certificate_report
actual_certificate=$(normalize_digest "$actual_certificate")
if ! [[ "$actual_certificate" =~ ^[0-9a-f]{64}$ ]]; then
  fail "The APK did not expose one parseable SHA-256 signing certificate digest."
fi
if [ "$actual_certificate" != "$expected_certificate" ]; then
  fail "The APK signing certificate does not match Crimson's pinned certificate."
fi
unset actual_certificate expected_certificate

if ! badging=$("$aapt" dump badging "$apk"); then
  fail "Android aapt could not inspect the signed APK."
fi
actual_application_id=$(printf '%s\n' "$badging" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)
if [ "$actual_application_id" != "$expected_application_id" ]; then
  fail "The APK application ID is not the immutable Crimson application ID."
fi
version_code=$(printf '%s\n' "$badging" | sed -n "s/^package: .* versionCode='\([0-9][0-9]*\)'.*/\1/p" | head -1)
unset badging
if ! [[ "$version_code" =~ ^[0-9]+$ ]]; then
  fail "The APK has no parseable positive version code."
fi

echo "Verified signed Crimson APK: application ID, version code, signature schemes, and pinned certificate are valid."
