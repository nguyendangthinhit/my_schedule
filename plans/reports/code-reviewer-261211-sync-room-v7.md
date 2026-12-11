# Code review: Room v7 + calendar sync (uncommitted, 2026-12-11)

Scope: `git diff` + untracked `sync/`, `SyncRejectionEntity`, tests. Spec: doc 14 §3,4,6,7,8; doc 13 §2,3,5.
Raw-SQL sweep: no remaining runtime reference to old column names in app/src/main (only in historical MIGRATION_2_3/3_4, which run on pre-v7 schemas, correct). Widgets/analytics use Kotlin properties only. Token not logged; no OkHttp logging interceptor; `SyncCredentials.toString` masked.

## High

### H1. ScheduleViewModel re-inserts soft-deleted default boards -> resurrects deletions on server + hard-deletes their events
`viewmodel/ScheduleViewModel.kt:198-209` (unchanged code, now consequential) + `toEntity` :406 + `ScheduleDao.insertBoard` (REPLACE) :27.
`allBoards` excludes `deleted_at IS NOT NULL`, so a soft-deleted default board (deleted by user here, or pulled as deleted from another device) fails both name and id check -> `repository.insertBoard(cat.toEntity())` with the same DefaultBoards UUID, `deleted_at = null`, `updated_at = now`, `dirty = 1`.
Failure: user deletes "Tài chính" on device B -> device A pulls the delete -> next time A creates ScheduleViewModel, the board is re-inserted with newer updated_at and pushed -> deletion undone on server and all devices. Also, REPLACE deletes the old row, so FK `ON DELETE CASCADE` hard-deletes all events of that board (and their reminders/completions); if those soft-deletes were still dirty they are never pushed, so server keeps them alive. Also defeats doc 14 §6 (defaults must never win).
Fix: remove this init loop (AppDatabase onCreate/onOpen already guarantees the 10 rows), or check via `getBoardByIdIncludeDeleted` and never write with dirty=1/updated_at=now.

### H2. Upgraded v6 installs still push demo data and "newer" default boards
v6->v7 AutoMigration (`AppDatabase.kt:37-43`) only renames. Existing v6 rows: 10 default boards have `dirty=1, updatedAt=<install/migration time>` (old onOpen seed and MIGRATION_3_4 :152,172), sample Aug-2026 events + completions have `dirty=1` (old seeder used `insertEvent`). New seeder fix only covers fresh installs; `SampleDataSeederTest` only tests fresh.
Failure A: first token on an upgraded phone pushes all sample events as real calendar data to Supabase (agent then reads them as user schedule).
Failure B (doc 14 §6/§10.8): user renamed "Công việc" on device 1 at time R; device 2 was installed (v6) after R and upgrades -> its default board with updated_at = install time > R is `applied` -> rename overwritten everywhere.
Fix: one-off step (manual Migration 6->7 or post-open fixup gated by a pref): set `updated_at=0, dirty=0` for default-UUID boards whose name/color/visibility/sort still equal defaults; mark sample events local-only (when `KEY_SEEDED_AUG_2026_V1` is true, match by title+date+board against `getSampleEvents()` since UUIDs are random) or ask user whether to accept.

### H3. Pull skips orphan child rows but still advances the cursor -> row lost permanently
`SyncEngine.kt:134-138` + `pull` :111-112; `SyncTables.kt` parentExists for events/reminders/completions.
Tables are pulled sequentially; a parent committed on server after the parent table's pull finished but before the child table's pull is not in Room yet.
Failure: agent creates event E + reminder R via MCP while a sync is between "events pull done" and "reminders pull" -> R skipped, cursor moves past R -> R never pulled again unless modified -> alarm does not ring (doc 14 §10 case 3). Same for completions, and for events whose board row was skipped.
Fix: on missing parent, stop the page before that row and do not advance the cursor past it (or persist orphans in a local retry table and re-apply after the next parent pull); at minimum pull again parent tables when orphans exist.

### H4. `stale` result force-overwrites a local edit made while the push was in flight
`SyncEngine.kt:81-85` (`apply(..., force = true)`).
Spec 4.1 protects concurrent edits for `applied` (markClean checks updated_at) but stale path ignores it.
Failure: push sends event v1 (T1); user edits title (T3 > server's T2) before response; server says stale with T2 row -> Room overwritten with T2, `dirty=0` -> user's T3 edit silently lost, never pushed.
Fix: if `local.updatedAt != sentUpdatedAt`, treat as normal (non-force) apply so newer local wins and stays dirty.

### H5. Non-IO exceptions escape `sync()` -> worker fails forever on one poison row
`SyncEngine.kt:54-62` only catches `HttpException`/`IOException`.
Uncaught: `IllegalArgumentException` from mappers in stale path (push has no per-row catch), `JsonDataException` (Moshi, RuntimeException) on a malformed response, `SQLiteConstraintException` in upsert inside pull transaction (whole page rolls back), `require(https)` in `SyncApi.create`.
Failure: server returns one stale row with a missing column -> every run throws at the same row -> push of later batches and the entire pull never run; `record()` never called so Settings shows no error. Same with a pull row that violates a constraint: page rolls back every time -> sync wedged.
Fix: catch per row in push stale branch (count as skipped), catch `SQLiteConstraintException` per row in pull, and a final `catch (e: Exception)` -> `Failed(retryable=false)` + record.

## Medium

### M1. `ExistingWorkPolicy.REPLACE` cancels a running sync
`SyncWorker.kt` `requestSync` (:54-61), called from `MainActivity.onStart` and every `onLocalWrite`.
REPLACE cancels in-progress work, not only pending. Rotation (onStop/onStart) or each user tap during sync cancels it; with frequent writes sync can starve and `onDataChanged` (alarm reschedule) can be cancelled after Room changed. Data is mostly safe (cursor saved after txn; re-push gets stale/equal) but alarms may not be rescheduled for pulled events until the next successful run.
Fix: use a separate name for debounced vs immediate, or `APPEND_OR_REPLACE`/KEEP when running; at least don't use REPLACE from onStart.

### M2. `@Upsert` + unique `(source, external_id)` can silently drop a pulled event
`SyncDao.upsertEvent`. Room Upsert: INSERT -> on any "UNIQUE" constraint error -> UPDATE by PK. If the unique failure is the `(source, external_id)` index (local row with other id holds the pair), UPDATE matches 0 rows: row dropped, counted as applied, cursor advanced. If the PK exists and the UPDATE hits the index, it throws (see H5). Low likelihood today (server enforces unique, app never sets external_id), but no detection. Fix: check `rowsUpdated`/lookup by (source, external_id) before upsert and log/skip without advancing.

### M3. Credentials/state contract traps for the upcoming QR screen
`SyncCredentialsStore.save` does not reset `auth_failed` or cursors; `SyncStateStore` has no reset. After 401 then rescan, sync stays `Skipped` forever unless caller remembers. Scanning a QR for a different server URL keeps old cursors -> incremental pull from foreign cursor, missing data. Also `allowBackup=true` with default rules backs up DataStore (`auth_failed`, cursors) and `sync_rejections`. Fix: `save()` (or a `connect()` use case) clears auth_failed, and clears cursors when baseUrl changes.

## Low
- L1. Pull overwrite of a previously rejected row leaves its `sync_rejections` entry -> phantom error count in Settings (`rejectionCount`). Clear rejection in `apply` when server row wins.
- L2. `eventFromRow` (`SyncRowMappers.kt:42-45`): every new pulled event gets `has_reminder=true` (plan decision), including events the user created on another device with reminder off -> unexpected alarms on device 2. Confirm with user, or derive from presence of pulled reminder rows.
- L3. Stale result without `server_row` or with missing parent -> row stays dirty and is re-pushed every run (no backoff/count).

## Positive
- Upsert instead of REPLACE in SyncDao (avoids cascade), markClean guarded by updated_at, cursor saved after txn, process Mutex + unique work, HTTPS enforced, no body logging, Keystore AES-GCM, rejection keyed by updated_at so user edit re-enables push. Migration test checks FK integrity and child rows.

## Unresolved questions
1. Should upgraded-device sample events be cleaned up or accepted as user data (H2)?
2. Default has_reminder for pulled events (L2) — product decision.
3. Doc 14 §3.3 field name for server time (`server_time` assumed).

**Status:** DONE_WITH_CONCERNS
