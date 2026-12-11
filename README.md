# Bright Future School: Store Room

An Android app for counting stock in the Bright Future School store room. It works fully offline and keeps all of its data in a local database on the phone.

> **All data in this repository is generated sample data.** The items, codes, and quantities were made up by [`tools/generate_sample_items.py`](tools/generate_sample_items.py). None of them describe the real store room.

## What is here so far

- **Data layer** (`app/src/main/java/com/umair/storeroom/data/`): a Room database with three tables.
  - `items`: code, name, category, unit, expected quantity
  - `count_sessions`: one stock count, with who counted and when it started and finished
  - `count_lines`: how many of one item were found in one session
- **Sample data**: 60 items in 7 categories (stationery, science lab, sports, cleaning, IT and AV, first aid, art). They load into the database the first time the app starts.
- **One screen**: a plain list of every item, which shows that the database works on a device.
- **Tests**: Robolectric tests for the schema rules, the sample data loader, and the list screen.

[ADR 0001](docs/adr/0001-local-first-schema.md) explains why the schema is local-first and shaped this way.

## Sample data

```sh
python3 tools/generate_sample_items.py            # rewrites app/src/main/assets/sample_items.csv
python3 tools/generate_sample_items.py --seed 7   # same items, different quantities
```

The script needs only Python 3, nothing else. A given seed always produces the same file, and the committed CSV comes from the default seed (2026).

## Build and run

You need JDK 17 and the Android SDK (compile SDK 36).

```sh
./gradlew testDebugUnitTest   # run the tests
./gradlew installDebug        # install on a connected phone or emulator
```

Or open the folder in Android Studio and run the `app` configuration.

## Project layout

```
app/src/main/java/com/umair/storeroom/
  ItemListActivity.kt       the item list screen
  data/                     entities, DAOs, database, sample loader, counting rules
app/src/main/assets/        sample_items.csv (generated)
app/schemas/                exported Room schema, one JSON file per version
docs/adr/                   architecture decision records
tools/                      sample data generator
```
