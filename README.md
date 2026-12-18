# Bright Future School: Store Room

An Android app for counting stock in the Bright Future School store room. It works fully offline and keeps all of its data in a local database on the phone.

> **All data in this repository is generated sample data.** The items, codes, and quantities were made up by [`tools/generate_sample_items.py`](tools/generate_sample_items.py). None of them describe the real store room. No real people or school records are used: the staff names in the tests ("Mrs Khan", "Mr Ali") are invented.

## What is here so far

- **Data layer** (`app/src/main/java/com/umair/storeroom/data/`): a Room database with three tables.
  - `items`: code, name, category, unit, expected quantity
  - `count_sessions`: one stock count, with who counted and when it started and finished
  - `count_lines`: how many of one item were found in one session
- **Sample data**: 60 items in 7 categories (stationery, science lab, sports, cleaning, IT and AV, first aid, art). They load into the database the first time the app starts.
- **Home screen**: a plain list of every item, and a **Start count** button.
- **Count screen**: the store keeper scans the shelf label's barcode with the phone camera (or picks the item from a searchable list), types the counted quantity and saves it.
  - Each count is written to the database as soon as it is saved, so it survives the app being killed. Reopening the app goes straight back to the open count.
  - Clear messages for a bad scan, a barcode that isn't a shelf label, an unknown item code, an empty or invalid quantity, and a refused or missing camera.
- **Tests**: Robolectric tests for the schema rules, input checks, the count screen's logic and the screens themselves. An on-device test checks that the scanner reads printed labels.

Decisions are recorded in [ADR 0001](docs/adr/0001-local-first-schema.md) (local-first schema) and [ADR 0002](docs/adr/0002-barcode-scanning.md) (barcode scanning with CameraX and ML Kit).

## Shelf labels

Each shelf label carries the item code (like `STA-001`) as a Code 128 barcode or a QR code. Any free barcode generator can make them for testing.

## Sample data

```sh
python3 tools/generate_sample_items.py            # rewrites app/src/main/assets/sample_items.csv
python3 tools/generate_sample_items.py --seed 7   # same items, different quantities
```

The script needs only Python 3, nothing else. A given seed always produces the same file, and the committed CSV comes from the default seed (2026).

## Build and run

You need JDK 17 and the Android SDK (compile SDK 36).

```sh
./gradlew testDebugUnitTest          # run the tests on the computer
./gradlew connectedDebugAndroidTest  # run the scanner test on a connected phone or emulator
./gradlew installDebug               # install on a connected phone or emulator
```

Or open the folder in Android Studio and run the `app` configuration.

## Project layout

```
app/src/main/java/com/umair/storeroom/
  MainActivity.kt           shows the home screen, or the count screen while a count is open
  count/                    input checks, messages and the count screen's view model
  ui/                       screens: home, count, item picker, barcode scanner
  data/                     entities, DAOs, database, sample loader, counting rules
app/src/main/assets/        sample_items.csv (generated)
app/schemas/                exported Room schema, one JSON file per version
docs/adr/                   architecture decision records
tools/                      sample data generator
```
