# ADR 0001: A local-first schema for items and count sessions

- Status: Accepted
- Date: 2026-12-11
- Written before any screen existed. The one screen added afterwards only lists items to show that the database works.

## Context

The app helps staff at Bright Future School count what is in the store room and compare it with what should be there. Some facts that shape the data:

- Counting happens inside the store room, where Wi-Fi and mobile signal may be weak or missing. A count must never stop or lose data because the phone is offline.
- There is no server yet. One phone may be all there is for a while. Later, several phones may need to share items and count results.
- Each item has a code printed on a shelf label (for example `STA-001`). People find items by that code.
- The expected quantity of an item changes over time as stock is bought and used. A count from last term has to keep showing the differences it showed back then.
- The catalogue is small: about 60 items in 7 categories.

## Decision

The phone holds the only copy of the data, in a local SQLite database accessed through Room. Every read and write goes to that database. No part of the schema depends on a server. Any sync added later will sit on top of this schema without replacing it.

```
items                         count_sessions               count_lines
-----                         --------------               -----------
code  PK  TEXT                id  PK  TEXT (UUID)          session_id  PK, FK -> count_sessions.id  ON DELETE CASCADE
name      TEXT                started_at   INTEGER         item_code   PK, FK -> items.code         ON DELETE RESTRICT, ON UPDATE CASCADE
category  TEXT (indexed)      finished_at  INTEGER NULL    expected_quantity  INTEGER  (copied from the item)
unit      TEXT                counted_by   TEXT            counted_quantity   INTEGER
expected_quantity INTEGER     note         TEXT NULL       counted_at         INTEGER
updated_at        INTEGER
```

The generated schema is in [`app/schemas/.../1.json`](../../app/schemas/com.umair.storeroom.data.StoreRoomDatabase/1.json).

### The choices, and why

1. **The item code is the primary key.** The code is already printed on the shelf label, so every phone gets the same code for the same item without having to coordinate. If phones are merged later, items can be matched by code. An auto-increment id would differ from phone to phone and would need a mapping table. If a code is ever corrected, `ON UPDATE CASCADE` carries the change into the count lines.

2. **Session ids are UUIDs created on the phone.** A count can start with no network, and two phones can never create the same session id.

3. **There is one count line per item per session.** The primary key is `(session_id, item_code)`. Counting an item again replaces its line (an upsert) instead of adding a second one, so totals can't be counted twice by mistake.

4. **Each count line keeps a copy of the expected quantity.** The line stores the expected quantity from the moment the item was counted. The difference for a past count stays the same even after `items.expected_quantity` changes. Without the copy, every old count would quietly change whenever stock was updated.

5. **Foreign keys protect the history.** Deleting a session deletes its lines, because lines mean nothing without their session. An item that appears in any count line cannot be deleted (`RESTRICT`), so a count can never point at an item that no longer exists.

6. **Category and unit are plain text columns, not separate tables.** With 7 categories and a handful of units that have no other attributes, extra tables would add joins and add nothing else. `category` is indexed because the list is sorted and grouped by it. Moving them into separate tables later is a simple migration.

7. **Quantities are whole numbers in the item's unit.** "12 boxes" is stored as `12` with unit `box`. Nobody counts half a box, and integers can't produce rounding errors.

8. **Times are epoch milliseconds in UTC.** `items.updated_at` is there so that changes can be detected when sync is added later.

9. **A session is open while `finished_at` is null.** A finished session can't be changed. The `StockCounts` class enforces this rule, as well as the bans on negative counts and unknown items, inside a transaction.

10. **Sample data ships as a CSV and is loaded into an empty database.** `tools/generate_sample_items.py` writes `app/src/main/assets/sample_items.csv`. On first start, it is loaded in one transaction, and only if the items table is empty. A CSV shows up readably in a diff. A prebuilt `.db` file (Room's `createFromAsset`) would be a binary blob that nobody can review.

11. **The schema is exported and committed** (`room.schemaLocation`), so every schema change can be seen in review and later migrations can be tested against it.

## Alternatives considered

- **Server first, with the phone as a cache.** Rejected: counting would depend on a connection the store room doesn't reliably have, and there is no server to talk to.
- **Counted quantity as a column on `items`.** Simpler, but it keeps only the latest count, so there would be no history, no record of who counted, and no way to compare one term with the next.
- **Integer auto-increment keys everywhere.** Rejected for items and sessions for the sync reasons in choices 1 and 2.
- **Working out differences from the item's current expected quantity.** Rejected: past results would change (see choice 4).

## Consequences

- Each schema change needs a Room migration and a new exported schema file.
- If the phone is lost, its data is lost until sync or export exists. `allowBackup` is off for now, so nothing leaves the device.
- Sync is not designed yet. The schema is ready for it (stable keys, UUIDs, `updated_at`, `counted_at`), but conflict rules (for example, the latest `counted_at` wins for a line) still have to be decided. Deleted rows leave no record behind, so sync would need tombstones.
- There is no record of stock movements (deliveries, items handed out). For now the expected quantity is edited directly. If a ledger of movements is needed, it will be a new table, not a change to these ones.
