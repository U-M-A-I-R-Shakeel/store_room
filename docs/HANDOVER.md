# Store Room app: handover for the school IT helper

This is what you need to install the Store Room app on the school's phones, keep the counts safe, and update the app later. You don't need to know how to program, except in the last section ("Building a new version").

## What the app does

The store keeper uses the app to count what is in the store room. They scan the barcode on each shelf label (or pick the item from a list), type how many they found, and save. When the count is finished, the head of admin opens **Count reports** to see, for every item, what was expected, what was counted, and the difference. The report can be sent from the phone as a CSV file, which opens in Excel or Google Sheets.

**Version 1.0.0** has no server behind it. Everything stays on the phone it was counted on, and the only way counts leave the phone is a CSV report someone chooses to share.

> The 60 items in the app are **made-up sample data**, not the real store room. Loading the real item list is a job for the next version (see "What is not done yet").

## Download

- Release page: https://github.com/U-M-A-I-R-Shakeel/store_room/releases/tag/v1.0.0
- The app: `store-room-1.0.0.apk` (about 23 MB) on that page
- Its checksum: `store-room-1.0.0.apk.sha256`
- A 2½-minute silent demo video: `store-room-1.0.0-demo.mp4`

## Which phones

- Android 7.0 or newer
- About 60 MB of free space
- A camera is optional. Without one, items are picked from the list.
- No Google account, no SIM and no internet connection are needed.

## Installing on a phone

1. On the phone, open the release page above in Chrome and tap `store-room-1.0.0.apk`. Or copy the APK onto the phone with a USB cable.
2. Open the downloaded file. Android will say it blocks apps from unknown sources: tap **Settings**, turn on **Allow from this source** for Chrome (or Files), then go back and tap **Install**.
   - If Play Protect warns that it doesn't recognise the developer, tap **More details**, then **Install anyway**. This happens because the app isn't on the Play Store.
3. Open **Store Room**. The list of items appears. The first time someone taps **Scan barcode**, Android asks to allow the camera: choose **While using the app**.
4. Optional, but recommended once the app works: turn **Allow from this source** off again (Settings → Apps → Special app access → Install unknown apps).

**Checking the download (optional):** on a computer, `shasum -a 256 store-room-1.0.0.apk` should print the same value as the `.sha256` file. The app is signed with the school's key. The key's SHA-256 fingerprint is:

```
39:A9:46:F7:15:F2:BD:07:B6:8A:59:D0:A3:E9:E0:E9:CA:71:B9:BE:2C:4B:7D:40:96:63:BA:33:C1:1B:97:F5
```

## Using it (for showing the store keeper)

1. **Start count**, then type your name.
2. **Scan barcode** and point the camera at a shelf label, or tap **Pick item** and search by name or code.
3. Type the **Counted quantity** and tap **Save count**. Each save is stored on the phone at once, so closing the app, a flat battery or a crash doesn't lose it.
4. When every shelf is done, tap **Finish**.
5. **Count reports** (on the first screen) shows the report. Tap **Share CSV** to send it by email, WhatsApp or Bluetooth, or save it to Drive.

The printable sample labels in the repository (`docs/sample-labels/`) are for trying the scanner. Real labels need a barcode (Code 128 or a QR code) that holds just the item code, for example `STA-001`.

## Keeping the counts safe: important

The counts exist **only on the phone** until someone shares a report.

- The app turns off Android's cloud backup and phone-to-phone transfer on purpose, so the counts and staff names don't end up in personal Google accounts. **A lost, broken or reset phone loses every count that wasn't exported.**
- **After every count, tap Share CSV and email the report to the school office** (or save it to the school's Drive). That file is the backup.
- **Uninstalling the app, or Settings → Apps → Store Room → Storage → Clear data, deletes all counts.** Don't do either to "fix" something without exporting first.
- Each phone has its own counts. Two phones don't see each other's counts.

## Updating the app

When there is a new version, install the new APK **over** the old one, the same way as above. **Don't uninstall first**: the counts are kept when you install over the old app.

This only works when the new APK is signed with **the same signing key** (next section). If Android says **"App not installed"** or "package conflicts with an existing package", the new APK was signed with a different key. Don't uninstall the old app: ask whoever built the APK to sign it with the school's key.

## The signing key: keep it safe

Android accepts an update only if it is signed with the same key as the installed app. The key is two files:

- `storeroom-release.jks`, the key itself. It was made by `tools/create_signing_key.sh` and is stored in `~/storeroom-signing/` on the computer that built version 1.0.0.
- `keystore.properties`, which holds the key's passwords. It is in the project folder on that computer.

Neither file is in the GitHub repository, and neither should ever be. What to do:

1. **Copy both files to two safe places** that the school controls, for example the school's password manager and an encrypted USB stick kept in the office safe.
2. Whoever builds the next version needs both files. Hand them over in person or through the password manager, **never by email or chat**.
3. If the key is lost, the app can't be updated. The only way out is to export every phone's reports, uninstall the app, and install a version signed with a new key. If the key is stolen, someone could make a fake update, so treat it like the office keys.

## Privacy and security in short

- **Camera:** used only to read barcodes, while the scanner is open. No photos or videos are taken or saved.
- **Stored on the phone:** the item list, the counts, the names typed in "Your name", and the last exported report. It is all inside the app's private storage, which other apps can't read, and none of it goes to a backup.
- **Network:** version 1.0.0 sends nothing anywhere. A later version with a sync server will send counts only to that server, and only over HTTPS: the build refuses a plain-HTTP server address.
- **No accounts, ads, analytics or tracking.**
- Other permissions Android shows are "run at startup", "prevent phone from sleeping" and "run foreground service". They come from Android's background-work library, which needs them to send queued counts to a server later. Version 1.0.0 doesn't use them.

The full review is in [security-review.md](security-review.md).

## Troubleshooting

| What you see | What to do |
|---|---|
| "App not installed" when updating | The APK was signed with a different key. See "Updating the app". Don't uninstall. |
| "App not installed" on a new phone | Free some space, and check the phone runs Android 7.0 or newer. |
| The scanner says the camera is blocked | Tap **Open settings** in the app, then Permissions → Camera → **Allow only while using the app**. |
| The scanner doesn't read a label | Use more light, hold the phone 10–20 cm away, and keep the barcode flat and whole inside the frame. Or use **Pick item**. |
| "… isn't a store room label" / "No item has the code …" | The label isn't a store-room label, or the item isn't in the app's list. Pick the item from the list. |
| The top bar says **Sync off** | Normal in version 1.0.0: there is no server. Counts leave the phone as CSV reports. |
| The share sheet is empty | Install Gmail, Google Drive or WhatsApp, or share by Bluetooth. |
| The CSV shows odd characters in Excel | Open it with Data → From Text/CSV and choose UTF-8. (The file already tells Excel it is UTF-8, so this is rare.) |
| The app crashed | Open it again: every saved count is still there. If it keeps happening, note what you tapped and tell the developer. |

## What is not done yet

- **The real item list.** The app ships with 60 made-up sample items. Loading the school's real list means replacing `app/src/main/assets/sample_items.csv` and building a new version. It is a developer job, about an hour.
- **A sync server.** To collect counts from several phones in one place, the school needs an HTTPS server that speaks the small API described in the README ("Mock sync server"). The app then needs rebuilding with that address.

## Building a new version (for someone technical)

You need a Mac, Linux or Windows computer with JDK 17 and the Android SDK (installing Android Studio gives you both). You also need the signing key files from the section above.

```sh
git clone https://github.com/U-M-A-I-R-Shakeel/store_room.git
cd store_room
# put keystore.properties here; edit storeFile to where the .jks is on this computer
tools/build_release.sh                                     # sync off, like 1.0.0
SYNC_URL=https://storeroom.example.org tools/build_release.sh   # with a sync server
```

Before building, raise `versionCode` (by at least 1) and `versionName` in `app/build.gradle.kts`, or phones won't install it as an update.

The script runs all the tests, builds the APK with the pinned tool versions, checks the signature, and writes `dist/store-room-<version>.apk` and its `.sha256`. Attach both to a new release on the GitHub repository's **Releases** page.
