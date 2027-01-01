#!/usr/bin/env bash
# Creates the release signing key, once. See docs/HANDOVER.md, "The signing key".
#
#   tools/create_signing_key.sh [folder]     (default: ~/storeroom-signing)
#
# Writes <folder>/storeroom-release.jks with random passwords, and
# keystore.properties in the project folder pointing at it. Both stay out
# of git (.gitignore). Every update of the app must be signed with this same
# key, or phones refuse to install it over the old version: back the folder
# and keystore.properties up somewhere safe, such as the school's password
# manager or an encrypted USB stick.
set -euo pipefail
cd "$(dirname "$0")/.."

dir=${1:-$HOME/storeroom-signing}
store=$dir/storeroom-release.jks
if [ -e "$store" ] || [ -e keystore.properties ]; then
  echo "A key already exists ($store or keystore.properties). Not replacing it." >&2
  exit 1
fi
mkdir -p "$dir"
chmod 700 "$dir"
password=$(openssl rand -base64 24 | tr -d '/+=' | cut -c1-24)

keytool -genkeypair -v \
  -keystore "$store" -storetype PKCS12 \
  -storepass "$password" -keypass "$password" \
  -alias storeroom -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Store Room app, O=Bright Future School" >/dev/null 2>&1
chmod 600 "$store"

umask 077
cat > keystore.properties <<PROPS
# Release signing key for Store Room. NEVER commit or share this file.
storeFile=$store
storePassword=$password
keyAlias=storeroom
keyPassword=$password
PROPS

echo "Created $store and keystore.properties."
echo "Back up both now. Without them no update can be installed over this app."
keytool -list -v -keystore "$store" -storepass "$password" | grep -E "SHA256:" | head -1
