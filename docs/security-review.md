# Security and quality review, version 1.0.0

A short review of the app before its first release, covering permissions, stored data, network calls and error paths. Each point says what was checked, what was found, and what was done about it. It was done by reading the code and the final release APK's manifest (`aapt2 dump`), and by running the release APK on an emulator.

## Summary

| Area | Finding | Status |
|---|---|---|
| Network | Release builds pointed at the emulator-only address `http://10.0.2.2:8080`. Android blocks plain HTTP in release, so phones would retry for ever and say "No connection". | **Fixed** |
| Network | A server reply with a non-number quantity threw an exception and stopped the sync run. | **Fixed** |
| Stored data | Cloud backup was already off, but Android 12+ still copies app data to a new phone during device transfer. | **Fixed** |
| Release build | No code shrinking: a larger APK with every class name readable. | **Fixed** (R8) |
| Release build | No signing setup and no repeatable build. | **Fixed** |
| Quality | No launcher icon (Android's default robot). | **Fixed** |
| Quality | With sync off, saved lines said "Waiting to sync". | **Fixed** |
| Tests | `CountViewModelTest` failed about 1 run in 3 when the computer was busy. | **Fixed** in the previous change (teardown waits for coroutines) |
| Network | The sync API has no login. | **Open**: needs the real server (see below) |

## Permissions

The release APK asks for:

| Permission | Why | Verdict |
|---|---|---|
| `CAMERA` | Reading shelf-label barcodes | Needed. It is requested only when **Scan barcode** is tapped, and refusing it leaves **Pick item** working. No photos are stored: frames go to the on-device ML Kit scanner and are dropped. |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Sync, and the "Offline" notice | Needed for sync. Unused while sync is off. |
| `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` | Added by WorkManager (background sync) | Normal for WorkManager, which needs them to keep queued work across reboots. Accepted. |
| `…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Added by AndroidX, private to this app | Harmless. |

**Exported components** (reachable by other apps):

- `MainActivity`: the launcher screen. It takes no data from intents.
- `SystemJobService`: needs `BIND_JOB_SERVICE`, which only the system holds.
- `DiagnosticsReceiver` and `ProfileInstallReceiver`: need `DUMP`, which only the system and adb hold.

The report `FileProvider` is not exported. It grants one-off read access to the file being shared, and it can only serve files in `cache/reports/`.

## Stored data

- **What:** the item list, count sessions and lines, the names typed as "Your name", the sync queue and log (the newest 1,000 entries), and the most recent exported CSV.
- **Where:** in the app's private storage (Room/SQLite database, and cache). Other apps can't read it on a phone that isn't rooted. The database is not encrypted. That is acceptable for stock counts and first names, and it keeps the app simple and fast. Encrypting it would add a library and a key to manage.
- **Backups:** `allowBackup="false"` was already set. **Fixed:** `data_extraction_rules.xml` now also excludes everything from Android 12+ cloud backup *and* device-to-device transfer. The handover document explains the trade-off: a lost phone loses counts that were not exported.
- **Exports:** each CSV replaces the previous one in the cache. The CSV writer escapes commas and quotes, and puts `'` before text starting with `= + - @`, so a spreadsheet can't run it as a formula (CSV injection).
- **Logs:** the app writes nothing to logcat. No `Log` calls or `printStackTrace`.

## Network calls

- **One destination:** `HttpSyncApi` talks only to `BuildConfig.SYNC_BASE_URL`, with 10-second connect and read timeouts, JSON bodies, and no cookies.
- **Fixed: HTTPS only in release.** Plain HTTP (`usesCleartextTraffic`) is allowed only in the debug manifest, for the local mock server. The release build now has **no** server unless one is given with `-PsyncUrl=https://…`, and building a release with an `http://` address fails. Without a server, sync is off in the app:
  - nothing is scheduled;
  - the top bar says **Sync off**;
  - lines say **Saved on this phone**;
  - the Sync screen explains that counts leave the phone as CSV reports.

  Counts are still queued, so a later build with a server sends them.
- **Fixed: malformed replies.** A `server_expected_quantity` that isn't a number now counts as a server error: it is logged and retried later. It no longer throws from the worker. A new test covers this, and a captive-portal HTML page.
- **Open: no authentication.** The mock server has no login, so a real server must add one, for example a per-phone token sent in a header, and use HTTPS. This is listed in the handover document under "What is not done yet".

## Error paths

These are the paths that can go wrong and what the user sees. Each one was checked in code and by the existing tests, and the starred ones also in the demo.

- Saving with no item chosen\* or an empty\*, non-numeric, negative or too-large quantity: a plain message under the field, and nothing is saved.
- An unreadable barcode, a barcode that isn't a shelf label, or an unknown item code: a message in the scanner, which stays open.
- Camera refused, blocked, missing, or failing to start: a message, with **Open settings** or **Pick item** offered.
- A database write that fails: "The count wasn't saved. Try again."
- The app killed mid-count\*: the open count and its saved lines come back when it reopens.
- CSV export failing: "The report couldn't be exported. Try again."
- Sync with no network, a 5xx reply or a malformed reply: retried with backoff and logged. A 4xx reply marks the line "Not accepted", and it isn't retried. A conflict waits for the keeper's choice.

## Release build

- **R8 shrinking:** `isMinifyEnabled` and `isShrinkResources` are on for release, with line numbers kept for crash reports. The demo was recorded on the shrunk APK, exercising the camera, scanner, database, report and share sheet.
- **Signing:** a 4096-bit RSA key in a PKCS12 keystore with a random password, made by `tools/create_signing_key.sh`. It is kept outside the repository (`.gitignore` covers `keystore.properties`, `*.jks` and `*.keystore`). `tools/build_release.sh` runs the tests, builds, checks the signature with `apksigner` and writes a SHA-256 checksum.
- **Versions:** `versionCode` 6, `versionName` 1.0.0. All dependency versions are pinned in `gradle/libs.versions.toml`, and Gradle itself by the wrapper.
