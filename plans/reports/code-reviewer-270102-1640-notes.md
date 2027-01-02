# Review: notes feature (uncommitted, Room v11)

Method: read the code and the server contract (0008_notes.sql, sync-routes.ts, app.ts) and traced interleavings by hand.
Gradle was not run; no test result is claimed here. Paths are under `app/src/main/java/com/example/`.

## Verdict

- High: none. No ordinary typing / pausing / leaving / sync / lost-answer / process-death sequence loses saved text or overwrites the other device's text.
- M1-M3 follow the spec's table 3.3 literally, so they need the user's decision, not only a code change. They are cheapest now, while v11 is unreleased.

## High

None.

## Medium

### M1. Pin on one side, text edit on the other: false duplicate (spec gap)
`sync/NoteStaleResolver.kt:28-31`
- a) Note synced with text T. Phone offline, user only pins it. Web edits the text to T2. Push is `stale`; `updated_at` differs from base and the text differs, so a copy with the OLD text T is created, and the pin is lost.
- b) Web only pins; phone edits the text and autosaves. Push is `stale`, so the phone text becomes a copy and the original goes back to T.
- `data/NoteRepository.kt:75,78-80` already merges both cases when the text is still unsaved. The result therefore depends on whether the 1 s autosave ran before the sync.
- Fix: one more local column holding a hash of title/body/label at the base version. Local hash == base: take the server row, re-apply the local pin. Server hash == base and server not deleted: keep the local text, set base to the server version, stay dirty.

### M2. Type, delete, Undo while the web has edited: typed text is gone (spec rule 3)
`sync/NoteStaleResolver.kt:28`, `viewmodel/NotesViewModel.kt:107`, `data/dao/NoteDao.kt` (`restore`)
- Web edits the note (not pulled yet). Phone types (V2 saved), user taps delete (V3). Sync runs 2 s later, is `stale`, local is deleted, so the server row replaces it. V2's text now exists nowhere.
- User taps "Hoàn tác" within its 10 s: `restore` matches 0 rows because the row is no longer deleted, the returned `false` is ignored, and nothing is shown.
- Fix: with the M1 hash, when the deleted local row has text that never reached the server, keep it as a copy that is already in the trash. At minimum, show a message when `restore` returns false.

### M3. Re-scan QR after the server was restored from an older backup: newer phone text replaced by older text (spec rule 2)
`sync/NoteStaleResolver.kt:28`, `sync/SyncDao.kt` (`markNotesDirty`)
- Phone holds V5, clean, base V5. Server is restored to V3. Re-scan marks it dirty; push has base V5, server has V3, so `stale`. `local.updatedAt == baseUpdatedAt`, so V3 overwrites V5. Calendar tables keep the newer row in this case.
- Rare, but it hits every note edited after the backup, with no copy.
- Fix: in rule 2, if `server.updatedAt < local.updatedAt`, set base to `server.updatedAt`, keep dirty and return true. The second push is then applied.

### M4. Every visit to Stats now calls Gemini again
`ui/screens/MainScreen.kt:136,337`, `viewmodel/AIWeeklyReviewViewModel.kt:72-74`
- The view model calls Gemini from `init`. As a bottom tab, Stats was kept by `saveState`, so switching tabs reused it. Now leaving by the Calendar tab or Back pops the entry and clears the view model; the next tap on the chart icon makes a new call, even if the user never opens the weekly review. Earlier AI answers on that screen are lost too.
- Fix: scope `reviewViewModel` to the activity, or load only when the weekly review is opened (`onNavigateToAIWeeklyReview` already calls `loadWeeklyReview()`).

## Low

- **L1. New note, lost answer, then a web edit: false duplicate.** `sync/NoteStaleResolver.kt:28-30`. Phone creates V1, server stores it, answer lost, no sync succeeds until the web edits it. Push V1 is `stale`, so a copy of V1 is made. With `base == null` the server can only have the row because it received ours, so if `local.updatedAt` is the only entry in `unconfirmed_versions`, the web edit started from V1. Fix: take the server row in exactly that case.
- **L2. Equal timestamps are trusted as "my own save".** `sync/NoteStaleResolver.kt:24`. If a note's stamp B is ahead of both clocks (phone clock was fast, then corrected), both sides stamp B+1. The phone marks itself synced while the server holds the web text, and the next phone edit overwrites it silently. Fix: when `server.updatedAt == sent.updatedAt`, also require the same text; otherwise treat it as a conflict. Needs care: `mayHaveSent` is also true for that version.
- **L3. Save failure after leaving the editor is silent.** `viewmodel/NoteEditor.kt:157-168`. Storage full: FAILED, user goes back, two retries over 10 s, then the text is dropped with only a log line. Fix: `onNotice` when `saved` is still false, ideally keeping the editor open.
- **L4. A failing notes table slows calendar sync.** `sync/SyncEngine.kt:62-72`, `sync/LiveSync.kt:47`. Calendar completes, but the run is `Failed`, so the in-app interval grows from 15 s to 5 min and Settings reports an error. This is also what the old server (HTTP 400) would cause: calendar sync no longer stops, it gets slow. Fix if wanted: report a notes-only failure without backing off.
- **L5. Old rejection not cleared.** `sync/NoteStaleResolver.kt:24-26`. V1 rejected, V2 stored but its answer lost, retry goes through the "mine" branch, which does not call `clearRejection`; Settings keeps counting one failed row. Fix: clear it there too.
- **L6. Temporary file.** `app/src/test/java/com/example/ui/TmpNotesShots.kt` writes to a hard-coded scratchpad path. Delete before commit.

## The two deviations

- **`unconfirmed_versions`: right, and needed.** `SyncScheduler.requestSync` uses REPLACE, so each autosave can cancel a worker whose push the server has already stored. With only `base_updated_at`, the next typed version would look like a conflict and create a false copy. It is cleared on every confirmed answer, and truncation at 700 characters is harmless.
- **Notes after calendar push AND pull: right.** Placing notes last in one list would still let a failed notes push block every calendar pull. Calendar order is otherwise unchanged. Remaining cost is L4.

## Checked, no problem found

- Typing during an in-flight push: base moves to the sent version, row stays dirty.
- Sync splits the open note: the editor finds the copy through `copyId(id, baseline.updatedAt)` and continues there; one copy only.
- Pull while typing, close during a save, delete with unsaved text, deleted elsewhere while typing.
- Coroutines: editor state is touched on the main thread only; the timer cancels only the delay, not a running write; `onGone` re-entering while the mutex is held does not deadlock; the watcher is cancelled on close.
- Push and pull contract: column names, nulls, batch sizes, cursor reset on re-scan, code-point length limits.
- v11 schema: only adds `notes`; no existing table changed.
- Privacy: no note text in logs; no AI code reads notes.

## Unresolved questions

1. M1-M3 change table 3.3. Does the user accept the extra local hash column, and should the web core (section 4.3) follow the same rules?
2. Stats is restored when returning to the Calendar tab from another tab, so reaching the calendar takes a second tap. The code comment says this is intended; the spec does not mention it.

**Status:** DONE_WITH_CONCERNS
