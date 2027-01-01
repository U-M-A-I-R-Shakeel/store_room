#!/usr/bin/env bash
# Builds the signed release APK, the same way every time.
#
#   tools/build_release.sh                          sync off (counts stay on the phone)
#   SYNC_URL=https://server.example tools/build_release.sh   with a sync server
#
# Needs JDK 17, the Android SDK (ANDROID_HOME or local.properties) and
# keystore.properties (tools/create_signing_key.sh). It runs the tests,
# builds with the Gradle wrapper and the versions pinned in
# gradle/libs.versions.toml, checks the signature, and writes
#   dist/store-room-<version>.apk and dist/store-room-<version>.apk.sha256
set -euo pipefail
cd "$(dirname "$0")/.."

[ -f keystore.properties ] || [ -n "${STOREROOM_KEYSTORE_PROPERTIES:-}" ] || {
  echo "No keystore.properties. Create the key with tools/create_signing_key.sh," >&2
  echo "or restore it from the backup (docs/HANDOVER.md, 'The signing key')." >&2
  exit 1
}
java -version 2>&1 | grep -q '"17' || echo "Warning: this build is tested with JDK 17." >&2

sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null)}
apksigner=$(ls -d "$sdk"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1)
[ -x "$apksigner" ] || { echo "apksigner not found: set ANDROID_HOME" >&2; exit 1; }

args=(--no-daemon --stacktrace)
[ -n "${SYNC_URL:-}" ] && args+=("-PsyncUrl=$SYNC_URL")

./gradlew "${args[@]}" clean testDebugUnitTest assembleRelease

apk=app/build/outputs/apk/release/app-release.apk
[ -f "$apk" ] || { echo "No signed APK was produced (is keystore.properties right?)" >&2; exit 1; }
"$apksigner" verify --min-sdk-version 24 "$apk"

version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
mkdir -p dist
out=dist/store-room-$version.apk
cp "$apk" "$out"
(cd dist && shasum -a 256 "$(basename "$out")" > "$(basename "$out").sha256")

echo
echo "Built $out ($(du -h "$out" | cut -f1)), sync: ${SYNC_URL:-off}"
cat "$out.sha256"
"$apksigner" verify --print-certs "$out" | grep -E "certificate SHA-256"
