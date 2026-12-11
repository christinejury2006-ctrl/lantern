#!/usr/bin/env bash
# Verify a Crimson APK without displaying the pinned certificate digest.
set -euo pipefail
set +x

if [ "$#" -ne 1 ]; then
  echo "Usage: CRIMSON_SIGNING_CERT_SHA256=<digest> $0 <signed.apk>" >&2
  exit 2
fi

apk=$1
expected_application_id=${CRIMSON_EXPECTED_APPLICATION_ID:-com.crimsonlibrary.app}
expected_certificate=${CRIMSON_SIGNING_CERT_SHA256:-}

if [ ! -f "$apk" ]; then
  echo "Signed APK does not exist." >&2
  exit 2
fi
if [ -z "$expected_certificate" ]; then
  echo "CRIMSON_SIGNING_CERT_SHA256 is required." >&2
  exit 2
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
  echo "The pinned signing certificate digest must contain exactly 64 hexadecimal characters." >&2
  exit 2
fi

# Signature verification output and certificate details remain captured; only a generic
# success result reaches logs. The digest is public information, but avoiding log output
# prevents accidental handling mistakes alongside the signing secrets.
"$apksigner" verify --verbose "$apk" >/dev/null
certificate_report=$("$apksigner" verify --print-certs "$apk")
actual_certificate=$(printf '%s\n' "$certificate_report" |
  sed -n 's/^Signer #[0-9][0-9]* certificate SHA-256 digest: //p' | head -1)
unset certificate_report
actual_certificate=$(normalize_digest "$actual_certificate")
if ! [[ "$actual_certificate" =~ ^[0-9a-f]{64}$ ]]; then
  echo "The APK did not expose one parseable SHA-256 signing certificate digest." >&2
  exit 1
fi
if [ "$actual_certificate" != "$expected_certificate" ]; then
  echo "The APK signing certificate does not match Crimson's pinned certificate." >&2
  exit 1
fi
unset actual_certificate expected_certificate

badging=$("$aapt" dump badging "$apk")
actual_application_id=$(printf '%s\n' "$badging" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)
if [ "$actual_application_id" != "$expected_application_id" ]; then
  echo "The APK application ID is not the immutable Crimson application ID." >&2
  exit 1
fi
version_code=$(printf '%s\n' "$badging" | sed -n "s/^package: .* versionCode='\([0-9][0-9]*\)'.*/\1/p" | head -1)
unset badging
if ! [[ "$version_code" =~ ^[0-9]+$ ]]; then
  echo "The APK has no parseable positive version code." >&2
  exit 1
fi

echo "Verified signed Crimson APK: application ID, version code, signature schemes, and pinned certificate are valid."
