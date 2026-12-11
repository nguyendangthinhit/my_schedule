# Code Review: AI chat history (multi-conversation, local Room)

## Scope
- New: data/entities/AiChatEntities.kt, data/dao/AiChatDao.kt, data/AiChatHistoryRepository.kt, viewmodel/ChatContextWindow.kt, ui/components/AiConversationListSheet.kt, schemas/.../8.json, 3 tests
- Modified: AppDatabase.kt (v8, AutoMigration 7->8), MyApplication.kt, AIChatViewModel.kt, AIScreen.kt
- Focus: races, wrong-conversation persistence, ordering, persistence failures, migration safety, crashes. User-made design decisions not relitigated.

## Overall
Solid. Migration is additive only (two new tables + index, no change to existing tables), 7.json untouched, no destructive fallback, migration test opens a real v7 file and checks old data survives. Conversation id is captured before launch, so the reply cannot land in another conversation, and switching is blocked while loading. No critical or high issues found.

## Critical
None.

## High
None.

## Medium

M1. Fallback replies after an AI error are persisted, including the error text. AIChatViewModel.kt:586-623 + finally at :636-638.
The `finally` guard only skips `isError = true`. Three error-path messages are not flagged `isError`:
- directLocalAnswer (:586) - fine to keep, it is a real answer.
- pasted-schedule fallback (:597) - text contains "AI đang không phản hồi được ... *(Lưu ý: $errorDesc)*".
- planning fallback "khung lịch MẪU" (:621) - same, with errorDesc.
These get saved, restored on reopen (without their cards), and fed back to the model as MODEL turns by ChatContextWindow. That conflicts with the decision "error messages not persisted" and pollutes later context with transient error text such as "429 Rate Limit".
Fix: mark the error-path fallback messages non-persistable. For example, add `persist: Boolean = true` to ChatMessage, set it to false on those two fallbacks (and on directLocalAnswer if wanted), then check it in `finally`. Another option is to persist only from the success path (:539) instead of from `finally`.

## Low

L1. A reply can be lost when the VM scope is cancelled mid-request. AIChatViewModel.kt:636-639, persist() :141.
If the VM is cleared while the request runs (the AI nav entry popped without saveState, e.g. the `popUpTo(Home)` path at MainScreen.kt:67), `persist` calls `viewModelScope.launch` on a cancelled scope and nothing happens. The user message is already saved, so the stored conversation ends with an unanswered USER turn. Note that `catch (e: Exception)` also catches CancellationException (pre-existing). The impact is a dangling user turn. Consecutive user turns already happen in-session after errors, so this is acceptable. A fix, if wanted, is to persist the reply via an app-level scope or `withContext(NonCancellable)`.

L2. Delete during the reply-persist window can bring back a "zombie" conversation. AiChatHistoryRepository.kt:39-46, AIChatViewModel.kt:133-138.
`isLoading` drops to false in the same tick that the reply-persist coroutine is launched. If the user deletes the current conversation within that window (they would need to open the sheet and confirm delete within ms, so very unlikely), the `insertConversation(IGNORE)` in appendMessage can run after the DELETE. That recreates the conversation with only the reply, titled from promptText. Optional fix: keep a `deletedIds` set in the VM, or hold isLoading until the persist finishes.

L3. openConversation can overwrite an exchange that just finished. AIChatViewModel.kt:110-131.
Sequence: open X (sheet closes, load suspends on the DB read), the user immediately sends in the old conversation, the reply finishes before the DB read returns. `loadConversation` then sees `isLoading == false` and replaces the view with X. Nothing is lost in the DB (it was persisted to the old id), but the exchange vanishes from screen. Guard: capture `_conversationId.value` before the read, and abort if it changed or if `_messages.value` changed (same idea as `onlyIfUntouched`). In practice the DB read is ms and the AI call is seconds, so this is very unlikely.

L4. Ordering and the persist guard depend on the wall clock. AiChatDao.kt:19, AIChatViewModel.kt:637.
Messages are ordered by `created_at` (System.currentTimeMillis). A backward clock change (NTP or manual) between turns reorders the restored history. During a request it makes `it.timestamp >= userMessage.timestamp` false, so the reply is silently not saved. The guard is not really needed: the loading bubble is filtered by `!it.isLoading`, and the last element is always the newly appended reply. Consider replacing it with an identity check (e.g. `it.id != lastMessageBeforeSend.id`), or ordering by rowid. Inserts are effectively append-only (REPLACE is never hit with an existing id).

L5. A blank reply could be persisted. AIChatViewModel.kt:535-543.
If the model returns only a JSON proposal and `cleanText` is empty, the blank MODEL text is saved and restored as an empty bubble. ChatContextWindow already filters blanks for context. Fix: add `it.text.isNotBlank()` to the finally guard.

L6. ClassCastException risk in the default factory. AIScreen.kt:60-62.
`applicationContext as MyApplication` crashes under any host that uses a different Application class (Compose previews, an androidTest with a custom app). Production is fine. A safe-cast with fallback to a null repo avoids it: `(... as? MyApplication)?.aiChatHistory`.

L7. Init reopen can jump back to the latest conversation. AIChatViewModel.kt:166-174.
When the VM is recreated (AI entry not restored), init reopens the most recently updated conversation, not the one the user last had open. This matches the stated "reopen latest" design; noted only.

## Verified OK
- Wrong-conversation reply: `conversationId` is captured before launch (:347). openConversation and newConversation return early while loading. Delete of the current conversation is blocked while loading, in both the VM and the UI.
- Init reopen vs. send: `onlyIfUntouched` + the `isLoading` check prevent clobbering a typed or sent message.
- appendMessage runs in one transaction (conversation IGNORE + message + touch), so an FK violation is impossible. A failed user-message save does not block the reply save (it creates the conversation itself).
- FK cascade works: Room already enables `foreign_keys` (existing schema has FKs), and the cascade is covered by a test.
- Migration: AutoMigration 7->8 adds only CREATE TABLE/INDEX. `fallbackToDestructiveMigration` is absent. Migration7To8Test seeds a v7 board and event and asserts they survive.
- Persistence errors are caught and logged, with no crash. The conversations flow has `.catch`.
- ChatContextWindow always keeps the latest message and drops leading MODEL turns (Gemini needs a user turn first).

## Recommended actions
1. M1: stop persisting the error-path fallback replies, or persist only on the success path.
2. L4 + L5: change the finally guard to an identity/non-blank check, dropping the timestamp comparison.
3. Optional: L3 guard, L6 safe-cast, L1 NonCancellable persist.

## Unresolved questions
- Should `directLocalAnswer` (a local DB answer given when the AI fails) count as an "error message" under the decision? Its text has no errorDesc, so it is probably fine to persist.

**Status:** DONE_WITH_CONCERNS
