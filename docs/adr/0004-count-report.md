# ADR 0004: The count report and its CSV export

- Status: Accepted
- Date: 2026-12-24

## Context

The head of admin needs to see, for one stock count, what was expected and what was found for each item, and how far apart they are. They also want the report as a file they can keep or send on. The school's phones are cheap: small screens (about 320 dp wide), little memory, and few apps installed. The store room may grow to a few thousand items.

## Decision

1. **One query, every item.** `ReportDao.observeRows` takes every item and LEFT JOINs that session's count lines. Items that weren't counted still appear, as "not counted", so a missed shelf can't hide. Expected comes from the count line when there is one (the number when it was counted, or the number the keeper chose in a conflict), otherwise from the item. The query is a Flow, so the report updates while a count is still going on.

2. **Report logic in plain Kotlin.** `Report` works out difference (counted minus expected), status and the summary, and is tested without Android. Rows are sorted short, over, not counted, then matching, with the largest difference first in each group, so the problems are at the top. The work runs off the main thread.

3. **Built for a small screen.**
   - A `LazyColumn` with stable keys draws only the rows on screen, so 2,000 items cost about the same as 20.
   - The summary is a few short sentences, so it reads without scrolling sideways.
   - The column headings stay pinned while scrolling.
   - Numbers sit in fixed-width columns and names wrap to two lines.
   - The status word ("short", "over") is written under the difference, so the report doesn't rely on colour alone.
   - Filter chips cut a long list down to the rows that matter.
   - Each row is read by TalkBack as one sentence.

4. **CSV for spreadsheets.** RFC 4180 quoting, UTF-8 with a byte-order mark and CRLF line endings, so Excel on Windows opens it correctly. Cells starting with `= + - @` are prefixed with `'` (CSV injection). Times are ISO 8601 UTC. Numbers are plain integers.

5. **Sharing through a FileProvider and the share sheet.** The file is written to the app's cache (only the newest export is kept) and shared with a `content://` link and a read grant, so no storage permission is needed. The share type is `text/*`, not `text/csv`. On a test phone image no app asked for `text/csv`, so the share sheet was empty. With `text/*`, Bluetooth, Chrome and most messengers appear, and they still get a `.csv` file name.

## Alternatives considered

- **Paging library.** Not needed yet: a test builds a 2,000-item report in under 2 seconds, and only the visible rows are drawn. It can be added if the store room reaches tens of thousands of items.
- **A table with horizontal scrolling.** Hard to read and use on a 320 dp screen.
- **PDF or Excel (.xlsx) export.** CSV opens everywhere, including Google Sheets, needs no extra library, and stays small to send over WhatsApp.
- **Saving to Downloads.** That needs a different storage API on each Android version. With the share sheet, the user can still save to Files or Drive.
