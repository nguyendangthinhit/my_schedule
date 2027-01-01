# Code review: optional reminder + live sync (uncommitted, 2027-01-01)

Method: static reading only. No Gradle, no device. Nothing below was reproduced at runtime.
Paths are relative to `app/src/main/java/com/example/`.

## High

### H1. Rescheduling through AI chat silently drops the bell the user had set (introduced)
`models/ai/AISuggestedScheduleItem.kt:57`, `viewmodel/AIChatViewModel.kt:457,466,816`, `util/AIScheduleContextHelper.kt:102-107`
- AI "move" = `delete_json` (old event) + `schedule_json` (new event). The actionable list sent to the AI has code, date, time, title, category: no bell, offset or important flag. The prompt also tells it to omit `remind` unless the user asks.
- Scenario: "Thi" has a 30-minute bell. User: "doi lich thi sang 14h thu 5". Confirms deletion, adds the new item. The new event has no bell; the user misses it. Before this change `hasReminder = true` was hard-coded, so a (15-minute) bell survived.
- Same for a move that goes through `find_slots_json`.
- Fix: put bell/offset/important in the actionable list and tell the AI to carry them over (`remind: true`); safer, when a reply has both blocks, carry it over in the app or show "lich cu co chuong, lich moi chua bat" on the card.

### H2. A pull while the edit screen is open corrupts the edit (existed before; 15 s loop makes it much more likely)
`ui/screens/AddEventScreen.kt:55-79,212-264`
State is partly keyed on `existingEvent` (date, category) and partly never refreshed (title, times, bell, offset, important). Save writes all of them.
- a) Date/category reset: user picks a new date; within 15 s the other phone edits, or the agent completes, this event. `eventDate` and `selectedCategory` jump back to stored values, other fields stay. Save stores the old date, toast says success. In the add form, a pulled board change resets the chosen category.
- b) Bell lost: this phone has a pulled event with the bell off and the user opens it. Meanwhile the other phone turns its bell on, or its reminder row lands in a later pull: `has_reminder` becomes 1 in Room, the switch still shows off. Fixing a typo and saving turns it off here and soft-deletes the shared reminder row. More reachable now, because pulled events start with the bell off.
- c) Deleted elsewhere: `existingEvent` becomes null, the effect at :61 sets the date to the selected calendar day, and Save falls into the "add" branch: a new event, new id, `source=app`, possibly wrong day.
- d) The remaining stale fields overwrite newer values from the other phone.
- e) Edit opened before Room has emitted (`events` starts as `emptyList()`): cold start from a widget, or process-death restore. The form stays blank with 9:00-10:30 and, now, bell off. Saving turns the existing bell off (before: forced on, 15 min).
- Fix: load the event once by id, init all fields from that snapshot, key only on `eventId`, wait for it before showing the form. On save, write only fields that differ from the snapshot; if the event is gone, say so instead of adding.

## Medium

### M1. "Find a time and remind me" does not turn the bell on (introduced)
`viewmodel/SlotRequestParser.kt` (PROMPT, `toRequest`), `models/MeetingSlot.kt`, `viewmodel/AIChatViewModel.kt:615,633-637`
- `remind` exists only for `schedule_json`. "Xep giup buoi hop tuan nay va nhac minh" produces a card with the box unticked: breaks the `remind: true` exception. Before, slot events always rang.
- Asking for other times builds a new `SlotProposal`, so a box ticked on the replaced card is lost.
- Fix: add `remind` to the block and `SlotRequest`, seed `SlotProposal.hasReminder` from it, and copy the value from the replaced card.

### M2. `isOnline()` is outside the try, so it can crash the app on Android 11 (introduced)
`sync/LiveSync.kt:25,48-52`
- `getNetworkCapabilities` is known to throw `SecurityException` sporadically on API 30 even with the permission (WorkManager guards the same call, b/163342798). minSdk is 28. Called every 15 s from `lifecycleScope` with no handler, one throw kills the app. The comment says errors here must not escape.
- Fix: move the `isOnline()` call inside the guarded block, treat an exception as offline or "try anyway"; add a test where `isOnline` throws.

### M3. Turning a bell off on one phone does not stick, and can come back (existed before)
`sync/SyncTables.kt:52`, `sync/SyncDao.kt:78-79`
- Phone A turns the bell off: reminder row soft-deleted. Phone B applies the deletion but keeps `has_reminder=1`, so B still rings at the default 15 min. If B then edits anything in that event, it recreates a 15-minute reminder, which syncs and turns the bell on again on A.
- The spec accepts per-device drift for turning off, but not the bell returning on A; it also conflicts with the new opt-in rule.
- Fix: when a pulled reminder is deleted, clear `has_reminder` if the event has no live reminder and is not important.

## Low

- L1 (existed before; more pulls now) Read-modify-write outside a transaction: `EventRepository.setEventCompletion`, `ScheduleViewModel.updateEvent/mergeIntoStored`, and the `stale` path in `SyncEngine.push` (:129-134; the pull path is in a transaction). If a pull lands between read and write, the old full row is written with a newer `updated_at` and pushed over the server's change; in the `stale` path a user edit can be overwritten. Window is milliseconds. Fix: wrap each in `withTransaction`.
- L2 (introduced) `SyncRowMappers.kt:47` decides the important-bell only at first insert. An important event first pulled when already completed, then unticked, stays silent though marked important. The next edit then also clears `is_important` and pushes that (`AddEventScreen.kt:233`).

## Tests
- No test covers H1, H2, M1's `remind`, or M2. H2 b/c are worth Robolectric/Compose tests.
- `AddEventScreen`, Study Planner and Weekly Review defaults are untested: reverting any of them to `true` keeps the suite green.
- `SyncEngineTest` fixture has `is_important=true`, so most pull tests only exercise the exception path; only one test covers the silent default. No test for an important+completed event or a deleted reminder.
- `LiveSyncTest` is sound for pacing/cancellation, but does not check that backoff survives an offline turn.

## Checked, no problem found
- Loop, WorkManager and manual sync cannot overlap (`RUN_LOCK`); `repeatOnLifecycle` cancels and restarts cleanly.
- Cancel mid-push: row stays dirty and is resent. Cancel mid-pull: transaction rolls back or the page is re-pulled; alarms are still reset through `NonCancellable`.
- A pull cannot overwrite a dirty newer local row, or turn a bell back on from the phone's own echoed reminder.
- 401 stops traffic; 429/5xx back off. About 20 requests/min per open phone, under the 120 limit.
- All event, board, completion and stay writes reach `onLocalWrite`. Shared OkHttp client does not accumulate interceptors or leak a token.
- No wrong statement found in the changed user-visible text.

## Unresolved questions
1. H1: on an AI move, should the new event inherit the old bell automatically, or should the card ask?
2. M3: should turning a bell off apply to both phones now that bells are opt-in?
