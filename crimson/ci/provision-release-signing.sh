#!/usr/bin/env bash
# Create/reuse Crimson's long-lived release key outside Git and upload it to the
# protected GitHub Actions environment. Run only after the installed-data migration
# gate in the signing runbook, on a trusted and backed-up persistent device. A current
# official Termux installation is supported; never use a temporary runner/cloud shell.
set -euo pipefail
set +x
umask 077

release_environment=crimson-release
repository_root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd -P)
default_keystore="${XDG_CONFIG_HOME:-$HOME/.config}/crimson/signing/crimson-release.p12"
keystore=${1:-$default_keystore}

for command_name in keytool sha256sum base64 gh; do
  if ! command -v "$command_name" >/dev/null 2>&1; then
    echo "Required command is unavailable: $command_name" >&2
    exit 2
  fi
done

mkdir -p "$(dirname "$keystore")"
keystore_parent=$(cd "$(dirname "$keystore")" && pwd -P)
keystore="$keystore_parent/$(basename "$keystore")"
case "$keystore" in
  "$repository_root"|"$repository_root"/*)
    echo "Refusing to place the release keystore inside the Git checkout." >&2
    exit 2
    ;;
esac
if [ -L "$keystore" ]; then
  echo "Refusing a symlinked release keystore; use its canonical external path." >&2
  exit 2
fi

if ! gh auth status >/dev/null 2>&1; then
  echo "GitHub CLI is not authenticated. Authenticate on this trusted workstation, then retry." >&2
  exit 2
fi

read -r -p "Key alias [crimson-release]: " key_alias
key_alias=${key_alias:-crimson-release}
if ! [[ "$key_alias" =~ ^[A-Za-z0-9._-]+$ ]]; then
  echo "The alias may contain only letters, digits, dot, underscore, and hyphen." >&2
  exit 2
fi

if [ -f "$keystore" ]; then
  echo "Reusing the existing keystore at the requested external location."
  read -r -s -p "Keystore password: " store_password
  printf '\n'
  read -r -s -p "Key password (leave empty if it is the same): " key_password
  printf '\n'
  key_password=${key_password:-$store_password}
else
  echo "Creating a new long-lived Crimson release key at an external location."
  read -r -s -p "Choose a strong keystore password: " store_password
  printf '\n'
  read -r -s -p "Confirm the password: " password_confirmation
  printf '\n'
  if [ "$store_password" != "$password_confirmation" ]; then
    echo "Passwords did not match." >&2
    exit 2
  fi
  if [ "${#store_password}" -lt 16 ]; then
    echo "Use a password of at least 16 characters." >&2
    exit 2
  fi
  key_password=$store_password
  CRIMSON_STORE_PASSWORD="$store_password" keytool -genkeypair \
    -keystore "$keystore" \
    -storetype PKCS12 \
    -storepass:env CRIMSON_STORE_PASSWORD \
    -keypass:env CRIMSON_STORE_PASSWORD \
    -alias "$key_alias" \
    -keyalg RSA \
    -keysize 4096 \
    -validity 36500 \
    -dname "CN=Crimson Android Release, OU=Mobile, O=Crimson Library" \
    -noprompt
fi
chmod 600 "$keystore"

# Validate both passwords without putting either one in argv or output. Importing just the
# selected alias into a temporary store proves that the private key can be recovered.
CRIMSON_STORE_PASSWORD="$store_password" keytool -list \
  -keystore "$keystore" \
  -storepass:env CRIMSON_STORE_PASSWORD \
  -alias "$key_alias" >/dev/null
validation_store=$(mktemp)
rm -f "$validation_store"
trap 'rm -f "${validation_store:-}"; unset store_password password_confirmation key_password certificate_sha256 existing_certificate' EXIT
CRIMSON_STORE_PASSWORD="$store_password" CRIMSON_KEY_PASSWORD="$key_password" keytool -importkeystore \
  -srckeystore "$keystore" \
  -srcstorepass:env CRIMSON_STORE_PASSWORD \
  -srcalias "$key_alias" \
  -srckeypass:env CRIMSON_KEY_PASSWORD \
  -destkeystore "$validation_store" \
  -deststoretype PKCS12 \
  -deststorepass:env CRIMSON_STORE_PASSWORD \
  -destkeypass:env CRIMSON_STORE_PASSWORD \
  -noprompt >/dev/null
rm -f "$validation_store"

certificate_sha256=$(
  CRIMSON_STORE_PASSWORD="$store_password" keytool -exportcert \
    -keystore "$keystore" \
    -storepass:env CRIMSON_STORE_PASSWORD \
    -alias "$key_alias" 2>/dev/null | sha256sum | cut -d' ' -f1
)
if ! [[ "$certificate_sha256" =~ ^[0-9a-f]{64}$ ]]; then
  echo "Could not derive the signing certificate digest." >&2
  exit 1
fi

# Creating the environment is idempotent. The certificate digest is public metadata and
# remains a readable environment variable so provisioning can refuse accidental key
# replacement. Private material is streamed to encrypted secrets over stdin, never passed
# in process arguments and never echoed.
gh api --method PUT "repos/{owner}/{repo}/environments/$release_environment" >/dev/null
existing_certificate=$(gh variable get CRIMSON_SIGNING_CERT_SHA256 --env "$release_environment" 2>/dev/null || true)
existing_certificate=$(printf '%s' "$existing_certificate" | tr -d '[:space:]:' | tr '[:upper:]' '[:lower:]')
if [ -n "$existing_certificate" ] && [ "$existing_certificate" != "$certificate_sha256" ]; then
  echo "Refusing to replace the certificate pinned in the GitHub release environment." >&2
  echo "Locate and reuse the original keystore; key replacement would break installed-app updates." >&2
  exit 1
fi
if [ -z "$existing_certificate" ]; then
  printf '%s' "$certificate_sha256" | gh variable set CRIMSON_SIGNING_CERT_SHA256 --env "$release_environment"
fi
base64 < "$keystore" | tr -d '\n' | gh secret set CRIMSON_KEYSTORE_BASE64 --env "$release_environment"
printf '%s' "$store_password" | gh secret set CRIMSON_KEYSTORE_PASSWORD --env "$release_environment"
printf '%s' "$key_alias" | gh secret set CRIMSON_KEY_ALIAS --env "$release_environment"
printf '%s' "$key_password" | gh secret set CRIMSON_KEY_PASSWORD --env "$release_environment"

unset store_password password_confirmation key_password certificate_sha256 existing_certificate

echo "Crimson signing secrets were provisioned in the GitHub environment: $release_environment"
echo "Back up the external keystore and its password now; GitHub secrets cannot be recovered."
