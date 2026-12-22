#!/usr/bin/env bash
# Signs a release APK so that it installs over every earlier Starmap release.
#
#   tools/sign-release.sh <input.apk> <output.apk>
#
# Releases up to 2.5.0 were signed with app/starmap-release.jks, whose password is in
# this public repository, so anyone could sign an "update". Each release is therefore
# signed by a private key, together with signing/lineage.bin: the old key's signed
# statement that the private key takes over from it. Android 13 and newer then keep the
# app and its data, and from that point refuse updates signed with the old key alone.
# Android 8 to 12 only look at the old signature, which is why the old key is still
# used here. They get the update too, but not the protection.
#
# Needs RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD and RELEASE_KEY_ALIAS for the private
# key. Set APKSIGNER if apksigner is not on the PATH.
set -euo pipefail

in=$1
out=$2
root=$(cd "$(dirname "$0")/.." && pwd)
apksigner=${APKSIGNER:-apksigner}

: "${RELEASE_STORE_FILE:?is not set}" "${RELEASE_STORE_PASSWORD:?is not set}" "${RELEASE_KEY_ALIAS:?is not set}"

prop() { sed -n "s/^$1=//p" "$root/keystore.properties"; }
OLD_STORE_PASSWORD=$(prop storePassword)
OLD_KEY_PASSWORD=$(prop keyPassword)
export OLD_STORE_PASSWORD OLD_KEY_PASSWORD RELEASE_STORE_PASSWORD

"$apksigner" sign --out "$out" \
  --lineage "$root/signing/lineage.bin" \
  --ks "$root/$(prop storeFile)" --ks-key-alias "$(prop keyAlias)" \
  --ks-pass env:OLD_STORE_PASSWORD --key-pass env:OLD_KEY_PASSWORD \
  --next-signer \
  --ks "$RELEASE_STORE_FILE" --ks-key-alias "$RELEASE_KEY_ALIAS" \
  --ks-pass env:RELEASE_STORE_PASSWORD --key-pass env:RELEASE_STORE_PASSWORD \
  "$in"

# Stop here rather than publish an APK that phones would reject, or one that new
# installs would tie to the old key. The certificate is public; only its key is secret.
expected=$(tr -d '[:space:]' < "$root/signing/release-cert.sha256")
certs=$("$apksigner" verify --min-sdk-version 33 --print-certs "$out")
if ! grep -qi "$expected" <<< "$certs"; then
  echo "The APK is not signed by the expected release certificate:" >&2
  echo "$certs" >&2
  exit 1
fi
"$apksigner" verify --min-sdk-version 26 "$out"
echo "Signed $out"
