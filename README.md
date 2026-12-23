# Bright Future School: Store Room

An Android app for counting stock in the Bright Future School store room. It works fully offline and keeps all of its data in a local database on the phone, then sends the counts to a server (a local mock for now) when the network is up.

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
- **Tests**: Robolectric tests for the schema and migration, input checks, the count screen, sync (queue, retries, conflicts) and the HTTP client. On-device tests check the scanner. Python tests cover the mock server.

Decisions are recorded in [ADR 0001](docs/adr/0001-local-first-schema.md) (local-first schema), [ADR 0002](docs/adr/0002-barcode-scanning.md) (barcode scanning with CameraX and ML Kit) and [ADR 0003](docs/adr/0003-sync-queue-and-conflicts.md) (sync queue and the conflict rule).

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

## Build and run

You need JDK 17 and the Android SDK (compile SDK 36).

```sh
./gradlew testDebugUnitTest          # run the app's tests on the computer
python3 -m unittest tools/test_mock_server.py   # the mock server's tests
./gradlew connectedDebugAndroidTest  # run the scanner tests on a connected phone or emulator
./gradlew installDebug               # install on a connected phone or emulator
```

Or open the folder in Android Studio and run the `app` configuration.

## Project layout

```
app/src/main/java/com/umair/storeroom/
  MainActivity.kt           shows the home screen, or the count screen while a count is open
  count/                    input checks, messages and the count screen's view model
  sync/                     sync engine, HTTP client, WorkManager worker, sync view model
  ui/                       screens: home, count, item picker, barcode scanner, sync, conflicts
  data/                     entities, DAOs, database, sample loader, counting rules
app/src/main/assets/        sample_items.csv (generated)
app/schemas/                exported Room schema, one JSON file per version
docs/adr/                   architecture decision records
docs/sample-labels/         sample shelf labels for testing the scanner
tools/                      sample data and label generators, mock sync server
```
