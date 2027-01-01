# Bright Future School: Store Room

An Android app for counting stock in the Bright Future School store room. It works fully offline and keeps all of its data in a local database on the phone, and can send the counts to a server when the network is up. Debug builds use a local mock server. The 1.0.0 release has sync off, because there is no real server yet.

**Version 1.0.0:** [download the signed APK and the demo video](https://github.com/U-M-A-I-R-Shakeel/store_room/releases/tag/v1.0.0). To install and look after it, see the [handover document](docs/HANDOVER.md).

> **All data in this repository is generated sample data.** The items, codes, and quantities were made up by [`tools/generate_sample_items.py`](tools/generate_sample_items.py). None of them describe the real store room. No real people or school records are used: the staff names in the tests ("Mrs Khan", "Mr Ali") are invented.

## What is here so far

- **Data layer** (`app/src/main/java/com/umair/storeroom/data/`): a Room database with five tables.
  - `items`: code, name, category, unit, expected quantity
  - `count_sessions`: one stock count, with who counted and when it started and finished
  - `count_lines`: how many of one item were found in one session
  - `sync_queue`: count lines still to send to the server, and their sync status
  - `sync_log`: every sync attempt and how it went
- **Sample data**: 60 items in 7 categories (stationery, science lab, sports, cleaning, IT and AV, first aid, art). They load into the database the first time the app starts.
- **Home screen**: a plain list of every item, and a **Start count** button.
- **Count screen**: the store keeper scans the shelf label's barcode with the phone camera (or picks the item from a searchable list), types the counted quantity and saves it.
  - Each count is written to the database as soon as it is saved, so it survives the app being killed. Reopening the app goes straight back to the open count.
  - Clear messages for a bad scan, a barcode that isn't a shelf label, an unknown item code, an empty or invalid quantity, and a refused or missing camera.
- **Sync**: every saved count is queued and sent to the server in the background when the phone has a network. While offline, counts wait in the queue, and failed sends are retried.
  - If the server expects a different quantity than the phone, a **Check quantities** screen lets the store keeper choose which number wins.
  - The **Sync** screen shows what is waiting, what needs a decision, and a log of every sync attempt.
- **Count report** (for the head of admin): open **Count reports** on the home screen, or **Report so far** during a count.
  - A summary at the top: how many items were counted, how many are short, over, matching or not counted, and the items with the largest shortfall.
  - One row per item with expected, counted and the difference (−3 short, +2 over). Problems are listed first, largest difference first. Filter chips show only short, over, not-counted or matching items.
  - **Share CSV** saves the report as a CSV file and opens Android's share sheet (email, WhatsApp, Drive, Bluetooth and so on). See [The CSV file](#the-csv-file).
- **Tests**: Robolectric tests for the schema and migration, input checks, the count screen, sync (queue, retries, conflicts), the HTTP client, and the report (numbers, CSV, sharing, and a 2,000-item list on a 320 dp wide screen). On-device tests check the scanner. Python tests cover the mock server.

The pre-release [security and quality review](docs/security-review.md) covers permissions, stored data, network calls and error paths.

Decisions are recorded in [ADR 0001](docs/adr/0001-local-first-schema.md) (local-first schema), [ADR 0002](docs/adr/0002-barcode-scanning.md) (barcode scanning with CameraX and ML Kit), [ADR 0003](docs/adr/0003-sync-queue-and-conflicts.md) (sync queue and the conflict rule) and [ADR 0004](docs/adr/0004-count-report.md) (the count report and CSV export).

## Download and demo

- **APK:** [`store-room-1.0.0.apk`](https://github.com/U-M-A-I-R-Shakeel/store_room/releases/download/v1.0.0/store-room-1.0.0.apk), for Android 7.0 or newer, with its [SHA-256 checksum](https://github.com/U-M-A-I-R-Shakeel/store_room/releases/download/v1.0.0/store-room-1.0.0.apk.sha256). It is signed with the school's release key, whose certificate SHA-256 is `39:A9:46:F7:…:1B:97:F5` (full value in the handover document).
- **Demo:** [`store-room-1.0.0-demo.mp4`](https://github.com/U-M-A-I-R-Shakeel/store_room/releases/download/v1.0.0/store-room-1.0.0-demo.mp4), 2 min 42 s with no sound, recorded on an emulator running the release APK. Chapters (approximate times):

  | Time | What it shows |
  |---|---|
  | 0:00 | The app opens and the 60 sample items load |
  | 0:11 | Sync is off in this build: counts stay on the phone |
  | 0:22 | Starting a count |
  | 0:37 | Saving before choosing an item gives a message, not a crash |
  | 0:43 | The camera permission is asked for only when scanning. The emulator's camera can't see a label, so the item is picked from the list instead |
  | 1:03 | Picking an item; an empty quantity is refused |
  | 1:21 | Saving a count |
  | 1:32 | Force-closing the app: the count is still there after reopening |
  | 1:44 | The report, the Short filter, and Share CSV |
  | 2:14 | Finishing the count; it stays under Count reports |

## Release build

Release builds are signed, shrunk with R8, and talk only to an HTTPS sync server, or to none.

```sh
tools/create_signing_key.sh        # once: makes the key outside the repo, and keystore.properties
tools/build_release.sh             # tests, build, signature check -> dist/store-room-<version>.apk + .sha256
SYNC_URL=https://server.example tools/build_release.sh   # the same, with a sync server
```

- **Without `SYNC_URL`, sync is off.** That is how version 1.0.0 is built, because there is no real server yet. The app says **Sync off**, lines say **Saved on this phone**, and counts leave the phone as CSV reports. They stay queued, so a later build with a server sends them.
- A release with an `http://` server address is refused. Plain HTTP works only in debug builds, for the mock server.
- The signing key and `keystore.properties` never go into git (see `.gitignore`). Every update must be signed with the same key, or phones won't install it over the old version. How to back the key up and hand it over is in [docs/HANDOVER.md](docs/HANDOVER.md#the-signing-key-keep-it-safe).
- Before a new release, raise `versionCode` and `versionName` in `app/build.gradle.kts`.

## Camera permission

The app asks for one permission, `CAMERA`, and only uses it to read barcodes. No photos are taken or saved. The camera is optional (`android.hardware.camera.any` is not required), so the app also installs on phones without one.

- The first time the keeper taps **Scan barcode**, Android asks for permission.
- If they refuse, the app says scanning needs the camera and that they can still use **Pick item**.
- The next tap explains why the camera is needed before Android asks again.
- If they choose "Don't allow" for good, the app says the camera is turned off and shows an **Open settings** button.
- On a phone without a camera, the app points the keeper to **Pick item**.

## Testing scanning

Each shelf label carries the item code (like `STA-001`) as a Code 128 barcode or a QR code. Sample labels are in [`docs/sample-labels/`](docs/sample-labels/). Use [`sheet.png`](docs/sample-labels/sheet.png) to show them all at once.

| Label | What should happen |
|---|---|
| `STA-001.png`, `SPO-003.png` (Code 128) | The item is chosen and the scanner closes |
| `LAB-005-qr.png` (QR) | The item is chosen and the scanner closes |
| `unknown-STA-999.png` | "No item has the code STA-999…" and the camera stays open |
| `not-a-label-ean13.png` | "…isn't a store room label…" and the camera stays open |

To make new labels, run `java -Djava.awt.headless=true -cp core-3.5.3.jar tools/MakeLabels.java`, where `core-3.5.3.jar` is [ZXing](https://repo1.maven.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar).

**On a phone:** install the app (`./gradlew installDebug`), open `sheet.png` on your computer screen or print it, start a count, tap **Scan barcode** and point the phone at a label.

**On an emulator:** the emulator has no real labels to look at, so you give its virtual camera a picture.
1. In Android Studio, open **Device Manager**, edit the virtual device, and set **Back camera** to **VirtualScene**. Or start it with `emulator -avd <name> -camera-back virtualscene`.
2. Put a label on the virtual room's wall: open the emulator's **Extended controls** (`…`), go to **Camera**, and add a label image as the wall image. Or run `adb emu virtualscene-image wall /full/path/to/docs/sample-labels/STA-001.png`.
3. Start a count in the app and tap **Scan barcode**.
4. In the emulator window, hold **Option** (Mac) or **Alt** (Windows/Linux) and use **W A S D** and the mouse to walk the camera to the wall until the label is inside the frame.

You can also start the emulator with `-camera-back webcam0` to use your computer's webcam and hold a label up to it.

**Automated checks:** `./gradlew connectedDebugAndroidTest` runs two on-device tests. One feeds generated label images through the same ML Kit scanner the camera uses. The other checks that a scanned label is saved and is still in the database after it is closed and reopened.

## Mock sync server

[`tools/mock_server.py`](tools/mock_server.py) is a small simulated server. It needs only Python 3 and uses sample data.

```sh
python3 tools/mock_server.py                  # listens on port 8080
python3 tools/mock_server.py --no-conflicts   # starts with the same quantities as the phone
python3 -m unittest tools/test_mock_server.py # its tests
```

It loads the same 60 sample items as the app. To give you conflicts to try, it starts with different expected quantities for **STA-001** (+10), **SPO-003** (+2) and **CLN-003** (−20).

The app's server address is set at build time:
- **Emulator:** `http://10.0.2.2:8080` (the computer running the emulator). This is the default.
- **Phone on the same Wi-Fi:** build with `./gradlew installDebug -PsyncUrl=http://<your computer's IP>:8080`.

Debug builds allow plain HTTP for this. A real server would use HTTPS.

### Endpoints

| Method and path | What it does |
|---|---|
| `GET /health` | `{"status": "ok"}` |
| `GET /items`, `GET /items/{code}` | The server's items and expected quantities |
| `POST /count-lines` | Accepts a count line (below). **200** `{"result": "accepted", "server_expected_quantity": n}` if the server expects the same quantity as the phone. **409** `{"result": "conflict", "server_expected_quantity": n, "phone_expected_quantity": m}` if not. **400** for a bad body, **404** for an unknown item. |
| `POST /count-lines/resolve` | The store keeper's decision: the count line plus `"winner": "phone"` or `"server"` and `"expected_quantity"`. If the phone wins, the server takes the phone's number. Returns 200. |
| `GET /count-lines` | Every count line the server has accepted |
| `GET /log` | The last 100 requests the server received |
| `POST /admin/items/{code}` | `{"expected_quantity": n}` changes the server's number, to create a conflict |
| `POST /admin/fail-next` | `{"count": 2, "status": 503}` makes the next count requests fail, to test retries |
| `POST /admin/reset` | Back to the starting data |

A count line looks like this:

```json
{"line_id": "<session id>:STA-001", "session_id": "<session id>", "item_code": "STA-001",
 "counted_quantity": 30, "phone_expected_quantity": 27, "counted_at": 1766480000000, "counted_by": "Mrs Khan"}
```

Sending the same `line_id` again replaces the earlier copy, so retries are safe.

## Testing sync

1. Start the mock server, then install and open the app on the emulator.
2. **Airplane mode on:** on the emulator, swipe down and turn on airplane mode, or run `adb shell cmd connectivity airplane-mode enable`. Start a count and save a few items, including STA-001.
   - The top bar shows **Offline · N waiting**, and each line says **Waiting to sync**.
   - `curl localhost:8080/count-lines` on the computer shows nothing has arrived.
   - Tapping **Sync** then **Sync now** logs a **No connection** attempt.
3. **Airplane mode off** (`adb shell cmd connectivity airplane-mode disable`). Within a few seconds the counts are sent: the lines say **Synced** and the server lists them.
4. **Conflict:** STA-001 comes back as a conflict, because the server expects 10 more. A banner appears. Tap **Review** and choose **Keep phone's** or **Use server's** number. The decision is sent and logged.
5. **Retries:** `curl -X POST localhost:8080/admin/fail-next -d '{"count":2,"status":503}'`, then save a count. The log shows **Server error**, then **Synced** once the retry gets through.

## The CSV file

`stock-count-<date>-<who counted>.csv`, one row per item, in the same order as the screen:

| Column | Example |
|---|---|
| `count_started` | `2026-12-24T09:26:24Z` (UTC) |
| `counted_by` | `Sample keeper` |
| `item_code`, `item_name`, `category`, `unit` | `STA-001`, `Blue ballpoint pens (box of 50)`, `Stationery`, `box` |
| `expected` | `20`: the quantity expected when the item was counted |
| `counted` | `17`, or empty if the item wasn't counted |
| `difference` | `-3` (counted minus expected), or empty |
| `status` | `short`, `over`, `match` or `not counted` |

The file is UTF-8 with a byte-order mark and Windows line endings, so Excel opens it with the right characters. Commas and quotes in names are escaped. Text that starts with `=`, `+`, `-` or `@` gets a leading `'`, so a spreadsheet won't run it as a formula.

## Testing the report on a small screen

The Robolectric test `ReportScreenTest` draws a 2,000-item report on a 320×569 dp screen (the size of a cheap 480×854 phone). It checks that the summary and column headings fit, that the list scrolls to the last item while the headings stay at the top, and that only the rows on screen are drawn.

To try it by hand with a long list:

1. Make a small, low-memory emulator, for example a 480×854, 240 dpi device with 1 GB of RAM.
2. Fill the database with 1,940 extra items and a finished count of 1,500 of them (all generated sample data, codes `LNG-0001` onwards). It adds to what is already there, and does nothing if it has run before. Uninstall the app first for a clean start.
   ```sh
   ./gradlew installDebug installDebugAndroidTest
   adb shell am instrument -w -e seedLongList true \
       -e class com.umair.storeroom.SeedLongList \
       com.umair.storeroom.test/androidx.test.runner.AndroidJUnitRunner
   ```
3. Open the app, tap **Count reports**. The summary reads **Counted 1500 of 2000 items** and **120 short, 30 over, 1350 matching, 500 not counted**.
4. Scroll to the bottom, try the filters, and tap **Share CSV**.
5. To check the file: `adb exec-out run-as com.umair.storeroom cat cache/reports/stock-count-*.csv`

On a 480×854, 2 GB emulator, flinging through all 2,000 rows of a release build had 3% janky frames (median frame 17 ms), measured with `adb shell dumpsys gfxinfo com.umair.storeroom`. Debug builds are much slower, so measure scrolling with a release build.

## Performance

Measured on a low-end emulator profile: how long the app takes to start, and how smoothly the item list scrolls, before and after one fix.

### Result

The fairest comparison installed the two builds one straight after the other on the same emulator (`tools/compare_builds.sh`), 4 runs each:

| Measure (median of 4 runs) | Before | After | Change |
|---|---|---|---|
| Startup, first frame | 868 ms | 789 ms | −79 ms (−9%) |
| Startup, item list on screen ("fully drawn") | 1382 ms | 1248 ms | −134 ms (−10%) |
| Scrolling the 2,000-item list: janky frames | 3.5% | 4.5% | no real change |
| Scrolling: median / 90th-percentile frame | 26 / 34 ms | 25 / 32 ms | no real change |

**The fix:** while the database loads, the app shows the static text "Loading…" instead of an animated spinner (`CircularProgressIndicator`). It is a two-line change in `MainActivity.kt`.

The fix doesn't touch scrolling, and scrolling didn't change.

Separate runs of 10, measured at different times, varied much more, because the emulator slows down when the computer is busy:

| Separate runs (median of 10) | Before | After |
|---|---|---|
| First frame | 1166, 1200 ms | 783, 861, 1050 ms |
| Fully drawn | 1727, 1746 ms | 1239, 1334, 1583 ms |
| Scrolling janky | 10.8%, 4.9% | 5.3%, 9.3% |

These runs also show the after build faster, but the gap between them (about 150–500 ms) is partly drift. That's why the back-to-back result above is the one to quote. A second back-to-back round was stopped because the computer was overloaded (load average 28). The raw output of every run is in [`docs/performance/`](docs/performance/).

### The low-end profile

An Android emulator set up like a cheap phone:

| | |
|---|---|
| System image | Android 16 (API 36), Google APIs, x86_64 |
| Screen | 480×854 pixels, 240 dpi (about 320×569 dp) |
| CPU | 2 cores |
| RAM | 1 GB requested (`hw.ramSize = 1024`). This system image raises it to 2 GB, which is what the phone reports. |
| App heap | 96 MB (`vm.heapSize`) |
| Graphics | SwiftShader: the CPU draws the screen, as on a phone with a weak GPU |

To make one, create any phone emulator in Android Studio's Device Manager, then set these lines in `~/.android/avd/<name>.avd/config.ini`:

```
hw.lcd.width = 480
hw.lcd.height = 854
hw.lcd.density = 240
hw.ramSize = 1024
hw.cpu.ncore = 2
vm.heapSize = 96
hw.gpu.mode = swiftshader_indirect
```

### How it was measured

1. **A benchmark build**, never debug. Debug builds are several times slower. The `benchmark` build type is the release build signed with the debug key and marked profileable, so profiling tools can attach.
   ```sh
   ./gradlew -PtestBuildType=benchmark installBenchmark installBenchmarkAndroidTest
   ```
2. **A long list:** the 2,000-item sample data from `SeedLongList`. See [Testing the report on a small screen](#testing-the-report-on-a-small-screen), and use the benchmark command above in place of step 2's install command.
3. On the emulator, `adb shell settings put global hide_error_dialogs 1`. A freshly booted emulator often shows "System UI isn't responding" over the app, which spoils the numbers.
4. `tools/measure_performance.sh 10`. It pins the compile state to `verify`, which is what a freshly installed APK has (no ahead-of-time compiled code), so Android's background compilation can't change the numbers between runs. It then measures:
   - **Startup:** it force-stops and starts the app 10 times. "First frame" is Android's `Displayed` time. "Fully drawn" is when the item list replaces the loading screen: the app reports it with `ReportDrawnWhen`, and Android logs it as `Fully drawn`.
   - **Scrolling:** it flings the home list up 10 times and down 10 times, in 10 rounds, and reads `adb shell dumpsys gfxinfo`. A frame is "janky" when it misses its display deadline.

The benchmark build doesn't allow plain HTTP, so it can't reach the mock server. Its 1,500 waiting counts stay queued, the same in both builds.

### Finding the slowest part

On the baseline, the screen sat on the spinner for about 560 ms after the first frame before the list appeared. A system trace of a cold start (`adb shell atrace --async_start -a com.umair.storeroom am wm view gfx dalvik sched`, then `atrace --async_stop`) showed:

- **The CPU was the bottleneck.** Room's query threads, which load the list, used only about 50 ms of CPU, yet spent 669 ms *runnable*: ready to work but waiting for a free core. The main thread was in the same position.
- **The spinner was what kept the cores busy.** An indeterminate spinner redraws every frame. During the wait, the app drew 13 frames, and the RenderThread spent 366 ms drawing them. That was the largest piece of CPU work the app chose to do while the data loaded. Each frame also costs the system compositor time.
- `simpleperf record -a -g` confirmed that the database work itself was small.

**Tried first and dropped:** opening the database on a background thread when the app starts, instead of on the first query. It shortened the wait between the first frame and the list by only about 30 ms (median), which is within the noise, so it wasn't kept.

**After the fix,** the same trace showed 4 frames drawn while loading (137 ms of RenderThread), and the query threads waited 170 ms for a core instead of 669 ms.

### Limits

- **An emulator, not a real phone.** On a cheap phone the GPU draws the screen, so the spinner costs less than here. It still costs a frame's CPU work every 16 ms on a weak CPU. Real phone timings will differ, but the direction should hold.
- **Noise.** The emulator's speed depends on what else the computer is doing, so single runs vary by several hundred ms. Compare builds back to back with `tools/compare_builds.sh before.apk after.apk`, rather than measuring them at different times.
- **One back-to-back round.** The −10% comes from one round of 4 runs per build. More rounds on a quiet computer would give a firmer figure.

## Build and run

You need JDK 17 and the Android SDK (compile SDK 36).

```sh
./gradlew testDebugUnitTest          # run the app's tests on the computer
python3 -m unittest tools/test_mock_server.py   # the mock server's tests
./gradlew connectedDebugAndroidTest  # run the scanner tests on a connected phone or emulator
./gradlew installDebug               # install on a connected phone or emulator
./gradlew installBenchmark           # a fast build to measure (see Performance)
tools/build_release.sh               # the signed release APK (see Release build)
tools/measure_performance.sh 10      # startup and scrolling numbers on a connected device
tools/compare_builds.sh a.apk b.apk  # compare two builds back to back
```

Or open the folder in Android Studio and run the `app` configuration.

## Project layout

```
app/src/main/java/com/umair/storeroom/
  MainActivity.kt           shows the home screen, or the count screen while a count is open
  count/                    input checks, messages and the count screen's view model
  sync/                     sync engine, HTTP client, WorkManager worker, sync view model
  report/                   report numbers, CSV writer, share intent, report view model
  ui/                       screens: home, count, item picker, barcode scanner, sync, conflicts, report
  data/                     entities, DAOs, database, sample loader, counting rules
app/src/main/assets/        sample_items.csv (generated)
app/schemas/                exported Room schema, one JSON file per version
docs/adr/                   architecture decision records
docs/sample-labels/         sample shelf labels for testing the scanner
tools/                      sample data and label generators, mock sync server, performance and release scripts
docs/performance/           raw output of the before and after measurements
docs/HANDOVER.md            installing, backing up and updating the app, for the school's IT helper
docs/security-review.md     the pre-release security and quality review
```
