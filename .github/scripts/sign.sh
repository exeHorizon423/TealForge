#!/usr/bin/env bash
# Re-signs APKs with the private key held in the repository secrets TF_KEYSTORE_BASE64 and TF_KEY_PASSWORD.
# The APK still updates an installation signed with the public test key: it carries a key rotation proof
# (APK Signature Scheme v3, Android 9 and newer). Without the secrets the test-key signature is left as it is.
set -euo pipefail

if [ -z "${TF_KEYSTORE_BASE64:-}" ] || [ -z "${TF_KEY_PASSWORD:-}" ]; then
  echo "::warning::Signing secrets are not set: this APK is signed with the public test key."
  exit 0
fi

apksigner="${APKSIGNER:-$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
printf '%s' "$TF_KEYSTORE_BASE64" | tr -d '[:space:]' | base64 -d > "$work/key.p12"
export TF_KEY_PASSWORD="$(printf '%s' "$TF_KEY_PASSWORD" | tr -d '[:space:]')"

old=(--ks app/tealforge-debug.keystore --ks-key-alias androiddebugkey --ks-pass pass:android)
new=(--ks "$work/key.p12" --ks-key-alias tealforge --ks-pass env:TF_KEY_PASSWORD)

"$apksigner" rotate --out "$work/lineage" --old-signer "${old[@]}" --new-signer "${new[@]}"
# build-tools 33 and newer would otherwise use the rotated key only from Android 13 on
rotation=()
if "$apksigner" sign --help 2>&1 | grep -q -- --rotation-min-sdk-version; then rotation=(--rotation-min-sdk-version 28); fi

for apk in "$@"; do
  "$apksigner" sign --lineage "$work/lineage" "${rotation[@]}" "${old[@]}" --next-signer "${new[@]}" "$apk"
  "$apksigner" verify --print-certs "$apk"
  rm -f "$apk.idsig"
done
