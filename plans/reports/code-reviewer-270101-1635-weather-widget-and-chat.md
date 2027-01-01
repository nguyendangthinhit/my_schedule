# Code review: weather on widgets, hourly background refresh, weather in AI chat

Scope: uncommitted changes in `app/src/main/java/com/example` and tests. Read only; no gradle run. Keyword results come from a Python port of the two regexes, not from the Kotlin code.

No critical issue. Two items should be fixed before commit (H1, M1), because both break the "never misleading" goal.

## High

**H1. Weather question missed by the keywords: the AI gets no guard at all.** `viewmodel/AIChatViewModel.kt:483`, `util/AiWeatherContext.kt:13-18`
When `isNeeded` is false nothing is appended, so the "do not guess" rule is missing too, while the system prompt tells the model to answer fully and confidently.
- Missed (simulated): "mai có cần mang ô không", "mai mang dù không", "mai có giông không", "mai rét không", "mai có gió không", "mai bao nhiêu độ", and unmarked "mai troi the nao", "mai lanh khong", "hom nay nong khong", "mai co nang khong", "mai co bao khong".
- Same gap when a weather follow-up ("còn ngày kia?") comes after the weather word has left the last 4 messages.
- Failure: "mai lanh khong" -> the model may invent a temperature. Needs a real-model check, but nothing in the prompt prevents it.
- Fix: always send one line in the else branch, as `buildStayContext(null)` does: "(Không gửi dự báo ở lượt này. KHÔNG đoán thời tiết; nếu người dùng hỏi thì nhờ nhắn lại có chữ "thời tiết".)". Also add: giông, rét, gió, mang ô, mang dù, bao nhiêu độ, trời thế nào, có nắng, có bão, trời lạnh, trời nóng.

## Medium

**M1. The place told to the AI may not be the place of the saved forecast.** `viewmodel/AIChatViewModel.kt:484`, `util/WeatherLocationResolver.kt:47`, `util/AiWeatherContext.kt:37`
`hasKnownLocation` reads the coordinates in prefs now; the forecast rows do not record where they are for. `resolve()` saves new coordinates before the fetch, and a failed fetch keeps the old rows.
- Failure: first launch, the worker started by `onStart` saves a Đà Nẵng forecast while the permission dialog is open. User allows, Hà Nội coordinates are saved, the Open-Meteo call times out. Chat then says the Đà Nẵng numbers are for "nơi điện thoại ở lần mở app gần nhất". Same when travelling Huế -> Hà Nội.
- The wording is also false when `resolve()` fell back (location off, no fix): the place is from an older open.
- Fix: in `WeatherRefresh.fetch`, after success, save whether that forecast used the default place, and read that flag for `atDevice`. To cover travel too, compare the coordinates of the last successful fetch with the saved ones. Reword to "nơi app lấy được vị trí gần đây nhất".

**M2. `weatherLocatedAt` is set even when the device was not located.** `viewmodel/ScheduleViewModel.kt:192`, `network/WeatherRefresh.kt:19-24`
`atDeviceLocation` returns true when the fetch succeeds, including for last/default coordinates.
- Failure: user lands in another city with location off and opens the app: old city is fetched, timestamp set. They turn location on and come back 5 minutes later: no refetch for up to an hour. This contradicts the field's comment. The old code had the same one-hour wait, so not a regression.
- Fix: return whether a fix was obtained. If not, retry on return after a short gap (e.g. 5-10 min), not every time, since a failed fix can cost 20 s and permission-denied users would hit the API on each return.

**M3. The "do not create events" rule can suppress a real request.** `util/AiWeatherContext.kt:48`, `:15`
"đi chơi" triggers the block, and the block stays for 4 user messages.
- Failure: "thêm lịch đi chơi với Lan tối thứ 7", or "mai có mưa không" then "ok thêm lịch chạy bộ 6h": the prompt contains "Hỏi thời tiết thì chỉ trả lời, không tự tạo lịch", so the model may answer with no `schedule_json`.
- Fix: "Nếu tin MỚI NHẤT chỉ hỏi thời tiết thì không tự tạo lịch; có nhờ thêm/xếp lịch thì vẫn làm như thường."

**M4. The AI cannot tell whether a named place is the forecast place, and is not told about a coming stay.** `util/AiWeatherContext.kt:37`, `:47`; `viewmodel/AIChatViewModel.kt:481`
- Failure A: phone in Đà Nẵng, user asks "cuối tuần Huế có mưa không". The block has no place name, so the model may present local numbers as Huế's, or refuse when the named place is where the phone is.
- Failure B: a stay in Huế is saved for Saturday, user asks "cuối tuần đi chơi được không". `needsStays` is false, the stay block says not to mention it, and the AI recommends Saturday from the current city's forecast.
- Fix A: add "App không biết tên nơi này; khi trả lời nói rõ đây là dự báo nơi máy ở". Fix B: send stays when weather is needed (touches the 2026-12-30 decision, ask the user).

## Low

- **L1. `sync/SyncWorker.kt:23-25`: the worker stays RUNNING during the weather call.** Connect and read timeouts are 10 s each, plus any wait for the lock. `NOW_WORK` uses KEEP, so an `onStart` in that window drops its sync request. LiveSync covers it about 15 s later. A debounced write (REPLACE) can cancel the weather call; the calendar sync is already done, so only the forecast is lost until the next run. Fix if wanted: `withTimeoutOrNull(15_000)` around the weather call.
- **L2. `sync/SyncAlarmReceiver.kt:30`: the Doze alarm syncs the calendar but not the weather.** A phone left idle overnight can show a forecast many hours old, so "khoảng 1 giờ một lần" in the docs is too strong. Either call `inBackgroundIfStale` there within the 45 s budget, or soften the docs.
- **L3. `util/AiWeatherContext.kt:38-44`: an old forecast is not flagged as old.** If Open-Meteo has failed for 3 days, the remaining days are still sent with only an update time. Add a line when it is older than about 12 h.
- **L4. Night hours are not in the parts (`models/DayWeather.kt`, 23h-6h).** Rain at 3h gives "khả năng mưa 80%" for the day with every part near 10%; "5h sáng mai chạy bộ có mưa không" has no data. Tell the AI that parts cover 6h-23h only.
- **L5. Keyword false positives:** "minh co mua sach khong", "can du bao nhieu buoi hoc", "trời ơi dời lịch họp", "dự báo doanh thu". Cost is extra tokens, plus M3.
- **L6. `network/WeatherRefresh.kt:36`, `viewmodel/ScheduleViewModel.kt:199`: clock moved back.** The age turns negative, so no refresh until the clock catches up. Treat a negative age as stale.

## Checked, no defect found

- Foreground/background order: background reads coordinates inside the lock; a foreground fetch waiting on the lock writes last. A background fetch after a foreground success is skipped as fresh, and after a foreground failure uses the newly saved coordinates.
- Cancellation: rethrown in both layers; `replaceWeather` is a transaction, so no half-written forecast.
- Calendar outcome: computed before the weather call; weather errors do not change the returned `Result`.
- `needsStays`: the refactor is equivalent, same regexes and same ambiguous set.
- Widget hours: the query range (00:00, next 00:00] matches `DayWeather.marks`; past hours are excluded.
- Coordinates are not in the prompt or the logs. Time zone is fixed to Vietnam app-wide.

## Test gaps

- No test for foreground vs background order, `refreshWeatherIfStale`, or a saved location with a failed fetch (M1).
- `SlotSuggestionFlowTest` only covers the null-weather path; no flow test passes a real forecast.

## Unresolved questions

1. Should stays be sent whenever weather is asked about (M4 B)?
2. Is weather during Doze wanted (L2), or is the WorkManager pace enough?

**Status:** DONE_WITH_CONCERNS
**Summary:** Locking, cancellation and calendar sync results hold up. The weak spot is what the AI is told.
**Concerns:** Fix H1 and M1 before commit; M2 and M3 are small and worth doing in the same pass.
