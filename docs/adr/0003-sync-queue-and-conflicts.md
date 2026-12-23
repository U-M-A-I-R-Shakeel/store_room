# ADR 0003: Syncing counts through a queue, with the store keeper settling conflicts

- Status: Accepted
- Date: 2026-12-23

## Context

Counts are made on the phone, often with no signal (ADR 0001). A server also keeps an expected quantity for each item, and someone may change it there, for example when a delivery is booked in. When the phone sends a count, both sides must agree on what was expected, or the difference between "counted" and "expected" means nothing.

There is no real server yet, so a small mock (`tools/mock_server.py`) stands in for it.

## Decision

1. **An outbox table, written in the same transaction as the count.** `StockCounts.record` saves the count line and its `sync_queue` row together. A count can never be saved without being queued, and the queue survives the app being killed. There is one row per count line: a recount updates the row and raises `revision`, so only the newest number is sent.

2. **WorkManager sends the queue.** After each save, after each decision, and when the app opens, a unique piece of work is queued. It waits until the phone has a network, then sends each pending line in the order it was counted.
   - A network error stops the run and WorkManager retries later. It also waits again for a network if there is none.
   - A 5xx reply is retried with exponential backoff (15 s, 30 s, 1 min, …).
   - Any other 4xx marks the line FAILED, because sending it again won't help.
   - **Sync now** tries straight away, even offline, so the keeper can see the attempt in the log.

3. **A reply only counts for the version that was sent.** A reply is applied only if the row's `revision` still matches. If the item was recounted while the request was in flight, the newer number stays PENDING and goes out next.

4. **Conflict rule: the server compares expected quantities, and the store keeper decides.** Each count line carries the phone's expected quantity. If the server's differs, it answers 409 with its own number, and the line becomes a CONFLICT. Nothing changes on either side until the keeper chooses on the conflict screen:
   - **Keep phone's number**: the server is told to use the phone's expected quantity.
   - **Use server's number**: the phone updates the item and that count line to the server's quantity, so the line's difference is worked out against it. It then tells the server it agrees.

   The decision is queued like a count, so it can be made offline. The counted quantity itself is never changed by a conflict: it is what the keeper saw on the shelf.

5. **Every attempt is logged** in `sync_log`: when, which line, the outcome (synced, settled, conflict, no connection, server error, refused), the HTTP status and a plain message. The sync screen shows the newest 200 entries.

6. **Plain HttpURLConnection and org.json**, both built into Android, so sync adds only WorkManager as a dependency.

## Alternatives considered

- **Last write wins (automatic).** Rejected: either a real delivery booked on the server, or the phone's knowledge, would be thrown away silently. The person standing in the store room is best placed to say which is right.
- **The server always wins.** Simple, but a wrong number on the server could never be corrected from the store room.
- **Sending straight from the screen, with no queue.** Counts made offline would be lost or need the keeper to resend them.
- **Retrofit and OkHttp.** Fine libraries, but two calls don't justify them.

## Consequences

- Database version 2 adds `sync_queue` and `sync_log`. The migration also queues counts saved before the update, so they are sent too.
- A conflict blocks only its own line. Other lines keep syncing.
- The log grows without limit. Trimming it (for example, keeping 30 days) is left for later.
- The mock server uses plain HTTP, so debug builds allow cleartext. A real server must use HTTPS.
