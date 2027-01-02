# TASK_STATE

## Đang làm
Nối agent lịch thật (mục 8 ở bảng Remaining): theo `TASK_STATE.md` của repo `Agent` (đọc 2027-01-01), server đã chạy từ 2026-12-28 và Samsung đã quét QR, đồng bộ lịch đạt; server nhận `stays` từ 2026-12-30. Còn nghiệm thu `stays` và cài lại app. Không gỡ app trên điện thoại: sao lưu Google đã tắt, 54 sự kiện mẫu chỉ có trên máy.

## Current task
**27. Nút AI trong ghi chú** — user giao 2027-01-02, code xong cùng ngày.
- Bấm "AI" ở màn viết: AI tổng hợp và viết lại ngay trong ô, lưu luôn; nút mũi tên đổi lại bản trước cho tới khi rời màn viết. `util/NoteAiWriter.kt`, `viewmodel/NoteEditor.kt`.
- Kiểm chứng: 327 test, 0 lỗi; lint và `assembleDebug` qua. Chưa thử AI thật.
- [ ] Repo `Agent` sửa D-45 và mục 6, 9 của doc ghi chú cho khớp (đã đưa user lời nhắn).

**26. Ghi chú trong app** — user giao 2027-01-02 theo `docs/agent-chinh/notes-design-web-and-app.md` mục 5; code xong cùng ngày, đã commit (chưa push).
- Room v11 (`notes`), đồng bộ, màn Ghi chú (danh sách, tìm, nhãn, ghim, Thùng rác, tự lưu), Thống kê chuyển lên đầu màn Lịch trình. Các chỗ làm khác doc: `DECISIONS.md` 2027-01-02.
- Theo doc mục 7, server có bảng `notes` đã lên mạng 2027-01-02 (app chưa tự kiểm). Chưa cài lên điện thoại, chờ user đồng ý.
- Review: `plans/reports/code-reviewer-270102-1640-notes.md`; đã sửa M1-M4, L2, L3, L5, L6 (user đồng ý M1-M3 ngày 2027-01-02). Còn L1, L4: chấp nhận.
- Kiểm chứng: 316 test, 0 lỗi; lint và `assembleDebug` qua (2027-01-02). Bỏ thử `mayHaveSent` thì 2 test mất câu trả lời trượt đúng như mong đợi. Chưa chạy trên máy, chưa chạy với server thật.
- [x] Bên repo `Agent` đã nhận luật xung đột mới; doc bản 2 chép về `docs/agent-chinh/` 2027-01-02, khớp với code app.
- [ ] Sau khi server lên: cài đè, test ca 14k ở `docs/testing-acceptance.md`.

**25. Dự báo trên widget và trong chat AI** — user giao 2027-01-01, code xong cùng ngày, đã commit và push.
- Phần trên lịch đã đủ từ task 22. Widget thêm khả năng mưa; `network/WeatherRefresh.kt` lấy dự báo khi app đóng; `util/AiWeatherContext.kt` gửi dự báo cho AI khi được hỏi.
- Review: `plans/reports/code-reviewer-270101-1635-weather-widget-and-chat.md`; đã sửa H1, M1, M2, M3, M4 A, L1, L3, L4, L6. Để lại L2 (báo thức 15 phút không lấy thời tiết), L5 (vài từ khoá bắt thừa, chỉ tốn thêm chữ).
- Sửa kèm: khoá đặt chuông ở `NotificationHelper.kt` nay nhả trên luồng nền; trước đó nhả trên luồng giao diện làm test thỉnh thoảng treo.
- Kiểm chứng: 267 test, lint, `assembleDebug` qua (2027-01-01); xem ảnh chụp Robolectric hai widget. Chưa cài lên máy, chưa thử AI thật.
- [ ] User test: ca 14j ở `docs/testing-acceptance.md`.
- Chờ user chọn: khi hỏi thời tiết có gửi kèm nơi ở cho AI không (M4 B), để AI biết ngày nào bạn ở nơi khác.

**24. Chuông là tuỳ chọn, tự đồng bộ** — user giao 2027-01-01, code xong cùng ngày, đã commit và push. User sẽ test sau, khi có máy.
- Chuông mặc định tắt ở mọi chỗ thêm lịch; nút chuông trên thẻ AI, ô nhắc trên thẻ chọn giờ họp; AI gửi `remind` khi người dùng nhờ nhắc. Luật: `docs/user-workflow.md` Luồng 7.
- `sync/LiveSync.kt`: app đang mở thì đồng bộ 15 giây một lần; sau khi ghi chờ 2 giây. Luồng 7b.
- Review: `plans/reports/code-reviewer-270101-1546-optional-reminder-live-sync.md`; đã sửa 2 lỗi nặng, 3 lỗi vừa và L2 (dời lịch bằng AI mất chuông, đồng bộ đè lên màn đang sửa...). Để lại L1: vài chỗ đọc rồi ghi không nằm trong một transaction, lệch nhau cỡ mili giây.
- Kiểm chứng: 259 test, lint, `assembleDebug` qua (2027-01-01). Chưa cài lên máy, chưa chạy với agent lịch và AI thật.
- [ ] User test trên máy: danh sách đủ ở `docs/testing-acceptance.md` mục 4b (gồm cả các task 21, 22, 23).
- App đóng: `sync/SyncAlarmReceiver.kt` đánh thức 15 phút một lần kể cả khi máy ngủ; sự kiện về trễ thì báo ngay. User chọn giữ nhịp 15 phút.

**23. AI trong app báo sai nơi, chỉ gửi nơi ở khi cần** — user giao 2027-01-01, code xong cùng ngày, đã commit và push. User sẽ test trên máy sau, khi có máy.
- `util/PlaceWarning.kt` (mới, cùng luật D-42 của agent chính) gắn cảnh báo lên thẻ qua `AiProposalChecker.annotate`; AI gửi thêm `place`, `meeting` trong `schedule_json`. `AIScheduleContextHelper.needsStays` quyết định có gửi nơi ở không. `SlotFinder` nhận tên nơi viết khác ("TP Đà Nẵng", "da nang").
- Review: `plans/reports/code-reviewer-270101-1200-ai-place-warning.md`; đã sửa lỗi nặng và các lỗi vừa, trừ câu "đều lúc bạn không ở X" vẫn vào chữ của chat (chủ ý, xem `DECISIONS.md`).
- Kiểm chứng: 238 test, lint, `assembleDebug` qua (2027-01-01).
- [ ] User test: ca 14f ở `docs/testing-acceptance.md`, với Groq và Gemini thật. Chưa cài lên máy.

**22. Đồng bộ nơi ở, thời tiết không bịa số** — user giao 2026-12-30 theo `D:\py\git\Agent\docs\handover-to-my-schedule-weather-and-stays.md`. Plan: `plans/261230-2240-stays-sync-and-honest-weather/plan.md`.
- `stays` vào `sync/` (đẩy, kéo, con trỏ, gửi lại khi quét QR), không đụng chuông/widget. Doc mới đã chép sang `docs/agent-chinh/`.
- Bỏ dự báo bịa ở app và widget; khả năng mưa theo buổi; ghi nguồn và giờ cập nhật; không log toạ độ. Room v10.
- Review (`plans/reports/code-reviewer-261230-2240-stays-sync-and-honest-weather.md`) tìm ra lỗi có từ trước, đã sửa: kéo xong sự kiện mà bảng sau lỗi thì sự kiện đó không được đặt chuông (`SyncEngine.kt`, nay đặt trong `finally`).
- Kiểm chứng: 221 test, build và lint qua (2026-12-30); xem ảnh chụp Robolectric khung thời tiết (sáng, tối), xem tuần, dải ngày. Chưa chạy trên máy thật, chưa gọi agent lịch thật.
- [ ] User test trên máy: ca 14d, 14e ở `docs/testing-acceptance.md`; migration v9→v10 trên dữ liệu thật; đồng bộ với agent lịch thật.
- Chờ user chọn: có làm dự báo theo nơi ở không (bàn giao mục 3.4; cần biết "Quê" là thành phố nào).

**21. Nơi ở trên lịch và gợi ý lịch họp** — user duyệt 2026-12-30. Plan: `plans/261230-1631-stays-on-calendar/plan.md`.
- Bước 1 (nơi ở) code xong 2026-12-30: bảng `stays` (Room v9), `data/StayRepository.kt`, `models/Stay.kt`, `viewmodel/StayViewModel.kt`, `ui/components/StayVisuals|StayManagerSheet|StayEditForm.kt`, tô màu trong `CalendarScreen.kt`. Thanh/thẻ sự kiện trên lịch nay có nền đục để màu nơi ở không lẫn vào chữ.
- Kiểm chứng: 161 test, build và lint qua; ảnh chụp Robolectric giao diện sáng/tối đúng ví dụ Quê/Đà Nẵng; nhập qua form lưu đúng. Review: `plans/reports/code-reviewer-261230-1631-stays-on-calendar.md`, 5 điểm đã sửa.
- Chưa kiểm chứng: cài lên máy (migration v8→v9 trên dữ liệu thật, bảng chọn ngày/giờ), ca 14b ở `docs/testing-acceptance.md`.
- Bước 1 đã commit (`ce3eae7`).
- Bước 2 (gợi ý giờ họp) code xong 2026-12-30: AI gửi `find_slots_json` (`viewmodel/SlotRequestParser.kt`), app tính giờ (`util/SlotFinder.kt`), thẻ chọn một giờ (`ui/components/SlotChoiceCard.kt`); ngày không có năm (`util/AiDateParser.kt`). Luật: `docs/user-workflow.md` Luồng 4c.
- Kiểm chứng bước 2: 199 test, build và lint qua; xem ảnh chụp thẻ. Review: `plans/reports/code-reviewer-261230-2049-meeting-slot-suggestions.md`, đã sửa 3 lỗi nặng, 6 lỗi vừa. Chưa thử với Groq/Gemini thật và trên máy: ca 14c.
- **Để sau, user test (chốt 2026-12-30):** chưa phần nào của task này chạy trên máy thật.
  - [ ] Cài đè APK lên Redmi (không gỡ app: sao lưu đã tắt, gỡ là mất lịch). Mở app, lịch cũ còn đủ (migration v8→v9).
  - [ ] Nơi ở: ca 14b. Gợi ý giờ họp với Groq/Gemini thật: ca 14c (`docs/testing-acceptance.md`).
- Phía agent lịch (2026-12-30): đã gộp đề xuất `stays`, commit; theo ghi chép bên đó server đã deploy, app gửi `stays` được. Bàn giao cho app: `D:\py\git\Agent\docs\handover-to-my-schedule-weather-and-stays.md`. Yêu cầu cảnh báo sai nơi đã viết, chờ bên đó làm: `D:\py\git\Agent\docs\change-proposal-place-conflict-warning.md`.
- Cảnh báo sai nơi và chỉ gửi nơi ở khi cần: xong ở task 23.
- Chờ user chốt: việc không ghi giờ có tính là bận cả ngày không (agent lịch: có; app: chỉ nhắc).

**20. Tắt sao lưu Android** — xong 2026-12-27 (user chọn).
- `allowBackup="false"`. `xml/backup_rules.xml`, `xml/data_extraction_rules.xml` vẫn loại key AI, token và con trỏ đồng bộ, vì Android 12+ có thể vẫn chép dữ liệu khi chuyển máy trực tiếp.
- Kiểm chứng: `util/BackupRulesTest.kt` 3 test (tên file lấy từ code); 145 test và lint qua. Bản đã tắt sao lưu chưa cài lên máy. Trước khi tắt, trên Samsung: chạy sao lưu kiểu đám mây vào kho thử trên máy (LocalTransport), danh sách file không có key AI, có đủ DB lịch. Chưa kiểm: khôi phục thật, chuyển máy, file token (máy chưa kết nối đồng bộ nên chưa có file), Redmi.

**19. Chữ khó đọc ở giao diện tối** — xong 2026-12-27 (user yêu cầu).
- Nguyên nhân: nền cố định đi với chữ theo theme, hoặc ngược lại. Sửa ở Weekly Review (thẻ gợi ý, tiêu đề), bảng chọn AI (tab AI và Cài đặt), màn Cài đặt (tên danh mục, chữ phụ, nút, thẻ đồng bộ).
- `theme/Color.kt` có `OnFixedLight`, `OnFixedLightVariant` cho chữ trên nền sáng cố định; `theme/Theme.kt` có `isDarkSurface()`. Thẻ có cả nền lẫn chữ cố định thì giữ nguyên.
- Kiểm chứng: 142 test và lint qua; xem ảnh chụp trên Samsung ở giao diện tối, xem nhanh Weekly Review ở giao diện sáng. Chưa rà bằng mắt: Lịch trình, Chi tiết danh mục, phần dưới của Thống kê.

**18. Báo rõ khi quét nhầm QR của app agent** — code xong 2026-12-26 (user yêu cầu).
- `sync/SyncQrPayload.kt`: địa chỉ `wss://` → "Đây là mã của app agent, không phải mã đồng bộ lịch". Nhận ra bằng địa chỉ, không bằng trường `v`.
- Kiểm chứng: test mới trượt trên mã cũ, qua trên mã mới; 142 test qua; đã cài đè lên Samsung. Chưa quét QR thật.

**17. Mã hoá key AI trên máy** — code xong 2026-12-26 (user yêu cầu), chạy đúng trên Samsung.
- `util/KeystoreCipher.kt` (mới, AES-GCM + Android Keystore) dùng chung cho token đồng bộ và key AI; `util/AiKeyVault.kt` (mới) đọc/ghi key đã mã hoá. `SyncCredentialsStore` giữ nguyên alias và định dạng nên token cũ vẫn đọc được.
- Key dạng thô của bản cũ tự chuyển khi mở app (`MyApplication` → `AiConfigHelper.encryptSavedPlainKeys`); chỉ xoá bản thô sau khi giải mã lại đúng, lỗi thì giữ và thử lại lần sau.
- Key mới không bao giờ ghi dạng thô: máy không mã hoá được thì key chỉ dùng tới khi đóng app, có câu báo. Khôi phục sao lưu sang máy khác thì phải nhập lại key.
- Kiểm chứng: `util/AiKeyVaultTest.kt` 8 test với bộ mã hoá giả (Robolectric không có Keystore). Samsung 2026-12-26 (cài đè): 2 key Gemini + 2 key Groq tự chuyển sang dạng mã hoá, không còn dạng thô, dữ liệu lịch giữ đủ; mở lại app vẫn gọi được Gemini.
- Key Groq sau khi chuyển: gọi được Groq trên Samsung 2026-12-27.
- Chưa kiểm chứng: Redmi; nhập key mới bằng tay trên máy.

**16. Study Planner, Weekly Review báo lý do khi AI lỗi** — xong 2026-12-26 (user yêu cầu).
- `AiErrorClassifier.describeOutsideChat/missingKey/unreadableReply` nêu lý do; `ui/components/AiErrorNotice.kt` hiện khung báo và nói rõ nội dung không phải của AI. Tiêu đề màn và ghi chú của sự kiện thêm vào lịch cũng không còn ghi "do AI" khi AI lỗi.
- Weekly Review: ô hỏi thêm cũng báo lý do; AI trả JSON rỗng/sai cấu trúc tính là lỗi; làm mới bị lỗi thì giữ bản AI lần trước; mở màn không còn gọi AI hai lần cùng lúc.
- Kiểm chứng: `viewmodel/AiFallbackReasonTest.kt` 14 test. Samsung 2026-12-26: Weekly Review có mạng, làm mới khi mất mạng, mở app khi mất mạng; Study Planner khi mất mạng: đều báo đúng.
- Key sai và ô hỏi thêm: đạt trên Samsung 2026-12-27. Chưa kiểm chứng trên máy: quá tải (mới có unit test).
- Giới hạn: Weekly Review chỉ dùng Gemini, người chỉ có key Groq sẽ thấy "Chưa có Gemini API Key". Study Planner chọn Groq mà Groq lỗi thì không thử Gemini (như trước).

**15. Báo đúng nguyên nhân lỗi AI** — code xong 2026-12-26 (user yêu cầu).
- `util/AiErrorClassifier.kt` (mới) phân loại lỗi: key sai/hết hạn/bị khoá, chạm giới hạn, quá tải, lỗi khác. Câu báo nêu đúng nhà cung cấp; lỗi 400 không do key hiện câu của máy chủ thay vì "key sai".
- Key sai có nhãn "🔴 Key không hợp lệ" trong bảng key (trước đây "Rate Limit"), bỏ nhãn khi lưu lại key. AI khác trả lời thay thì chú thích vẫn nói key đang sai.
- `AiConfigHelper.runWithKeys` dùng chung cho Gemini và Groq: lỗi do nội dung yêu cầu thì không thử key khác; quá tải không gắn nhãn cho key.
- Che key trong câu báo của máy chủ (Google chép nguyên key khi key bị khoá, review tìm ra); chú thích chuyển AI không kèm câu của máy chủ vì được lưu và gửi lại cho AI.
- Kiểm chứng: `viewmodel/AiErrorReportingTest.kt` 12 test; 118 test qua, lint qua. Gửi key giả tới máy chủ thật 2026-12-26: Groq trả 401 `invalid_api_key`, Gemini trả 400 `API_KEY_INVALID`, khớp test. Ca key bị khoá dựa trên mẫu lỗi reviewer nêu, chưa gặp thật.
- Samsung 2026-12-27, key giả: chat báo key sai, bảng key có nhãn đỏ cho cả Gemini và Groq; Gemini sai mà Groq đúng thì Groq trả lời kèm chú thích key Gemini sai. Chưa gặp thật: giới hạn, quá tải, key bị khoá.

**14. Chuông của việc đã xong/đã xoá vẫn kêu** — code xong 2026-12-26 (user yêu cầu).
- `NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets` nay huỷ chuông của mọi sự kiện đã xoá, đã hoàn thành, đã tắt nhắc hoặc thuộc danh mục đã xoá (`ScheduleDao.getEventIdsWithoutReminder`); sự kiện bị dời về trước thì huỷ chuông ở giờ cũ; có `Mutex` để các lượt không chạy chồng.
- Tick, xoá sự kiện, xoá danh mục trong app và tick từ widget đều gọi hàm này. Các hàm đó trong `ScheduleViewModel` bắt buộc có `context` để không bị quên.
- Nút "Hoàn thành" ở `ImportantEventActivity` nay luôn đặt là xong (trước đây đảo trạng thái, việc đã tick có thể bị bỏ tick).
- Kiểm chứng: `util/ReminderCancelTest.kt` 8 test (6 test trượt trên mã trước khi sửa); 106 test qua. Samsung: tick huỷ chuông, bỏ tick đặt lại, tick nhanh 5 lần vẫn đúng, xoá thì huỷ.
- Chưa kiểm chứng: widget trên máy thật (máy không đặt widget nào của app); nút "Hoàn thành" ở màn sự kiện quan trọng; hành vi trên Redmi.

**13. Bỏ tick hoàn thành phải xoá mọi dòng của ngày đó** — code xong 2026-12-26 (user yêu cầu). Plan: `plans/261225-0045-untick-removes-every-completion-row/plan.md`.
- `ScheduleDao.softDeleteCompletionsOnDate` xoá mềm mọi dòng của ngày, đóng dấu lại cả dòng đã xoá (review tìm ra: agent có thể vừa làm sống dòng đó trên server mà app chưa kéo về); `getCompletionIncludeDeleted` ưu tiên dòng đang tick, rồi dòng chưa xoá (gồm cả dòng bỏ tick từ trước Room v4 không có `deleted_at`). `EventRepository.toggleCompletion` nay gọi `setCompletion`.
- Bỏ tick một ngày chưa có dòng nào thì không ghi gì (trước đây tạo một dòng đã xoá, vô ích).
- Kiểm chứng: 4 test mới trượt trên mã cũ, 1 test cho ca review tìm ra trượt trên bản sửa đầu, nay đều qua; 98 test qua; `assembleDebug` qua. Cài đè lên Samsung 2026-12-26, thử bằng một sự kiện tạm: tick/bỏ tick nhiều lần chỉ dùng một dòng hoàn thành, Thống kê về 0.
- Chưa kiểm chứng trên máy: ca hai dòng trùng và ca dòng đã xoá (cần agent lịch thật, mới có unit test); widget (máy không đặt widget nào của app).

**12. Sửa app trước khi nối với agent lịch** — code xong 2026-12-24 (user yêu cầu từ repo `Agent`, sửa ở bản clone ổ D). Plan: `plans/261224-1720-fix-sync-before-calendar-agent/plan.md`.
- Sự kiện từ 23 giờ trở đi lưu `end_time` nhỏ hơn `start_time` (23:30-00:30) nên agent lịch sẽ từ chối. Nay cắt về `23:59` lúc lưu và lúc đẩy (`util/EventTimeRules.kt`).
- Mốc nhắc, dấu hoàn thành bị từ chối vì thiếu dòng cha thì kẹt mãi. Nay dòng có mã `parent_missing` được gửi lại mỗi lần đồng bộ (`SyncDao.clearParentMissingRejections`).
- Review tìm thêm lỗi có từ trước, đã sửa: bấm hoàn thành/sửa sự kiện làm mốc nhắc về 15 phút; đồng hồ máy chậm thì sửa/xoá bị hoàn tác; quét QR nay gửi lại toàn bộ lịch; dấu hoàn thành đã bỏ tick từ trước v4; lỗi SQLite tạm thời làm mất dòng kéo về.
- Kiểm chứng: 7 test mới trượt trên mã cũ, qua trên mã mới; toàn bộ `testDebugUnitTest` qua (93 test trong mã nguồn). Chưa cài lên máy.
- Bản ổ C đã gộp 2026-12-26 (merge `fff1656`, gồm cả commit `514786f`); 93 test qua trên bản gộp (kết quả từ build cache của Gradle).

**11. Sự kiện từ nguồn ngoài (Gmail...)** — code xong 2026-12-12. User hỏi đọc Gmail trong app; chọn **giữ thiết kế**: đọc Gmail là việc của Calendar_Asisstant ở repo `Agent` (hoãn), app chỉ nhận lịch qua đồng bộ.
- App: `Event.source` + `sourceLabelOf` (`models/Event.kt`); danh sách sự kiện ở Home hiện "Từ Gmail"/"Từ Slack"... khi `source` khác `app`.
- Sửa lỗi có từ trước: sửa sự kiện hoặc bấm hoàn thành dựng lại cả dòng từ model UI, làm `source` về `app`, mất `external_id`, `location`, `reminder_note`, `created_at`, cột lặp, rồi đẩy lên agent lịch. Nay chỉ chép các trường màn hình sửa được vào dòng đang có (`mergeEditedEvent` trong `ScheduleViewModel.kt`).
- Kiểm chứng: 84 test qua (`viewmodel/EventSourceAndMergeTest`); cài Samsung, mở app không lỗi. Chưa thấy nhãn trên máy thật vì chưa có sự kiện từ nguồn ngoài (cần agent lịch).

**10. Lịch sử chat AI (nhiều cuộc chat)** — xong 2026-12-12, user test tay trên Samsung đạt (ca 17). User chọn: nhiều cuộc chat, gửi tin gần nhất theo giới hạn ký tự, chỉ lưu chữ.
- `data/entities/AiChatEntities.kt`, `data/dao/AiChatDao.kt`, `data/AiChatHistoryRepository.kt`, Room v8 (AutoMigration 7→8), `viewmodel/ChatContextWindow.kt` (8 000 ký tự thay mốc 10 tin), `ui/components/AiConversationListSheet.kt`; `AIChatViewModel` (mở lại cuộc gần nhất, mở/xoá/tạo mới, lưu tin hỏi + câu trả lời), nút lịch sử thay nút "Làm mới hội thoại" trong `AIScreen`.
- Kiểm chứng: 82 test qua (thêm `Migration7To8Test`, `AiChatHistoryRepositoryTest`, `ChatContextWindowTest`); cài Samsung, migration v7→v8 trên dữ liệu thật giữ đủ (số liệu ở `docs/testing-acceptance.md` ca 16; DB trước khi cài sao lưu ở scratchpad phiên).
- Sửa sau review (`plans/reports/code-reviewer-261212-ai-chat-history.md`): chỉ lưu câu trả lời thật của AI (câu dự phòng khi AI lỗi có kèm lỗi không lưu, câu rỗng không lưu); thứ tự tin theo `rowid` (không phụ thuộc đồng hồ máy); mở cuộc chat không ghi đè khi người dùng vừa gửi tin; `as?` khi lấy `MyApplication`. Bỏ qua (thấp): ViewModel bị huỷ giữa lúc AI trả lời thì cuộc chat kết thúc bằng câu hỏi chưa có trả lời; xoá cuộc chat đúng lúc câu trả lời vừa lưu có thể tạo lại cuộc chat chỉ có câu trả lời. 82 test qua, cài lại Samsung.

**9. Dọn rủi ro bảo mật nhỏ** — xong 2026-12-11 (user "làm luôn"). Log HTTP: Gemini NONE, Groq/ngày lễ BASIC; bỏ log tiền tố key; gỡ Firebase + plugin `google.services`; ngừng nạp lịch mẫu (bỏ `seedSampleDataIfNeeded`, `markEventsLocalOnly`, `SampleDataSeederTest`; giữ `getSampleEvents` cho migration 6→7). 74 test qua, `assembleDebug` qua, cài Samsung mở app không crash. Gỡ Firebase làm Gradle cần tải `concurrent-futures 1.1.0` (đã tải, build offline chạy lại được).
- User xác nhận 2026-12-11: chat Gemini và Groq chạy bình thường sau khi đổi log.

**8. Cả app theo giờ Việt Nam + thời tiết theo vị trí máy** — code xong 2026-12-11 (user yêu cầu). `DateUtils.applyVietnamTimeZone` gọi ở `MyApplication` + khi đổi múi giờ; `util/WeatherLocationResolver.kt` (vị trí máy → lần trước → Đà Nẵng); `MainActivity` xin quyền vị trí rồi làm mới thời tiết; bỏ `WeatherHelper.getLastKnownCoordinates`. Test `VietnamTimeZoneTest`, `WeatherLocationResolverTest`; 75 test qua; đã cài Samsung, màn xin quyền vị trí hiện khi mở app.
- User xác nhận trên Samsung 2026-12-11: cấp quyền vị trí, thời tiết ra Đà Nẵng.
- Chưa kiểm chứng: Redmi (nhà cung cấp vị trí mạng của ROM nội địa).

**7. Chuông theo giờ Việt Nam (D-24)** — xong 2026-12-11: `DateUtils.EVENT_ZONE`, `NotificationHelper.scheduleEventReminder`; đặt lại chuông ưu tiên `reminder_note`. Test `util/EventZoneAlarmTest` (máy giờ Paris vẫn kêu đúng giờ VN); 71 test qua; đã cài Samsung. "Hôm nay" trên giao diện: xong ở task 8.

**6. Màn kết nối đồng bộ (quét QR, doc 14 mục 8.1)** — code xong, 70 unit test qua, cài lên Samsung chạy được (2026-12-11). User chọn "làm QR như doc".
- `sync/SyncQrPayload.kt` (đọc QR `{url, token}`, chỉ HTTPS), `sync/SyncConnection.kt` (thử `/status` bằng token mới, chỉ lưu khi được chấp nhận, đo lệch giờ, đồng bộ lần đầu), `viewmodel/SyncSettingsViewModel.kt`, `ui/components/SyncSettingsCard.kt` (thêm 1 mục vào `SettingsScreen`). Thư viện `zxing-android-embedded` 4.3.0 (quét trên máy, không cần Google Play Services; tự xin quyền camera).
- Kiểm chứng: migration v6→v7 trên dữ liệu thật của Samsung giữ đủ (số liệu ở `docs/testing-acceptance.md` ca 15); DB trước khi cài đã sao lưu ra laptop (scratchpad phiên 2026-12-11).
- User xác nhận trên Samsung 2026-12-11: màn quét QR mở được, đứng dọc (đã sửa khoá ngang mặc định của ZXing).
- Chưa kiểm chứng: quét QR thật (chưa có agent lịch để tạo QR thật); hành vi trên Redmi.

**5. Seeder theo doc 14 mục 6 + Room v7 + code đồng bộ với agent lịch** — code xong, review xong, 64 unit test qua (2026-12-11). User duyệt "làm việc số 2, làm luôn việc số 3". Plan: `plans/261211-1516-room-v7-and-calendar-sync/plan.md`.
- Seeder: 10 danh mục mặc định `updated_at=0`, `dirty=0`; lịch mẫu chỉ cục bộ; bỏ vòng tự xoá sự kiện trùng.
- Room v7 (AutoMigration 6→7): `events.start_date`→`date`, `boards` snake_case, bảng `sync_rejections`. Test chạy migration trên file DB v6 thật: dữ liệu và reminders/completions còn nguyên.
- `sync/`: push (applied/stale/rejected, chỉ bỏ dirty khi `updated_at` chưa đổi), pull (con trỏ từng bảng, phân trang, giữ cột chỉ có ở app, xung đột theo `updated_at`), 401 dừng, 429/5xx thử lại; WorkManager 15 phút + 5 giây sau mỗi lần ghi + khi mở app; token Keystore.
- Sửa sau review (`plans/reports/code-reviewer-261211-sync-room-v7.md`): bỏ vòng tạo lại danh mục mặc định trong `ScheduleViewModel` (hồi sinh danh mục đã xoá + REPLACE xoá dây chuyền sự kiện); migration 6→7 đặt danh mục mặc định chưa sửa và lịch mẫu về không-đẩy; dòng con thiếu cha không đẩy con trỏ; `stale` không ghi đè chỉnh sửa mới; bắt mọi lỗi thành `Failed`; mở app dùng KEEP (không huỷ lần đang chạy); `SyncEngine.connect` bỏ cờ 401 + con trỏ.
- Còn biết (thấp): `@Upsert` gặp trùng (`source`,`external_id`) với id khác thì bỏ qua dòng; `stale` thiếu `server_row` sẽ gửi lại mỗi lần.
- Chưa kiểm chứng: cài lên máy (migration v6→v7 trên dữ liệu thật của user); đồng bộ với server thật (agent lịch chưa có).
- Màn kết nối: xong ở task 6.

**4. Đặt lại chuông sau khởi động lại máy** — code xong, chờ test tay trên máy (xem dưới).
Chi tiết task 4 — code xong, build/test tự động qua, CHƯA cài lên máy (điện thoại mất kết nối adb 2026-11-21), chờ test tay. User duyệt "vá luôn".
- Máy đích thật: **Redmi K60 Ultra ROM nội địa** (HyperOS/MIUI, không có Google Play Services). Samsung SM-A325F (Android 13) chỉ để test. Code đúng cho cả hai: AlarmManager chuẩn AOSP, không phụ thuộc Google Play Services.
- Làm gì: `util/BootReceiver.kt` (nhận `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `QUICKBOOT_POWERON` của Xiaomi/HTC → `rescheduleAllAlarmsAndRefreshWidgets` qua `goAsync()`); manifest thêm quyền `RECEIVE_BOOT_COMPLETED` + receiver (`exported=false`); `util/BootReceiverTest.kt` (2 test Robolectric); doc: `deployment.md` mục 2b (cấu hình HyperOS/MIUI), `testing-acceptance.md` mục 11, user-workflow, architecture, DECISIONS, ISSUES.
- Đã kiểm chứng: `testDebugUnitTest` 48 test, 0 lỗi. Test chính: manifest đăng ký đủ 4 action; `BOOT_COMPLETED` đặt lại chuông của sự kiện tương lai từ Room.
- Chưa kiểm chứng: `installDebug`; khởi động lại máy thật trên Samsung; **toàn bộ hành vi trên Redmi** (đặc biệt chặn "Tự khởi động" của HyperOS/MIUI: các điều kiện ghi ở deployment.md 2b là hiểu biết chung, chưa thử trên máy thật). Receiver `exported=false` nhận được broadcast hệ thống theo tài liệu Android nhưng chưa thử trên máy.
- Cần user: cắm lại Samsung để cài; test khởi động lại trên Samsung rồi Redmi (`testing-acceptance.md` mục 11).
- Chưa làm, ngoài phạm vi: nút trong app mở thẳng màn hình "Tự khởi động" của Xiaomi. (Đặt lại chuông khi đổi múi giờ: không cần, chuông là mốc tuyệt đối theo giờ VN.)

## Đã hoàn thành
| Mục | Nội dung | Xong (ngày) |
|---|---|---|
| Vá hàng rào AI thêm/sửa/xóa lịch | `viewmodel/AiProposalChecker.kt`: báo mã xóa không khớp, cảnh báo trùng/đụng giờ (trùng hệt thì bỏ tick sẵn), cảnh báo khi AI thiếu/sai ngày-giờ-tên, bỏ bịa lịch mẫu khi AI đã trả lời (lịch mẫu lúc AI lỗi có nhãn, không tick). 46 test, 0 lỗi. User test tay đạt | 2026-11-21 |
| Room v6 | Thêm `events.location`, `reminder_note`, `source`, `external_id` + unique (`source`,`external_id`); `MIGRATION_5_6`; bỏ `fallbackToDestructiveMigration`. Hoãn đổi tên cột đến khi làm sync. User test tay đạt (lịch cũ còn, thêm/sửa/xóa đúng) | 2026-11-21 |
| Sự kiện quan trọng nổi ngoài màn hình | `events.is_important` (v5), kênh thông báo riêng, full-screen intent, `ImportantEventActivity`. User test tay đạt | 2026-11-21 |
| Setup bộ kit | Rà soát doc, viết bộ doc dự án cũ (`docs/`), điền 5 file hướng dẫn | 2026-11-20 |

## Verification and blockers
- Kiểm chứng 2026-11-21: `testDebugUnitTest` 46 test, 0 lỗi; `assembleDebug`, `installDebug` qua; app chạy trên `RF8R6009JNY`; user test tay đạt cả 3 task. Kết quả test tay do user báo, chưa có log chi tiết từng ca.
- Lưu ý: `ExampleRobolectricTest` (mẫu template) từng fail ngắt quãng `FileSystemAlreadyExistsException`; chạy lại thì pass (ISSUES.md).
- Doc đồng bộ `calendar-sync-my-schedule.md` đã có và đã duyệt (2026-11-23) ở repo chính `D:\py\git\Agent\docs/`, đã copy vào `docs/agent-chinh/`. Kiểm 2026-12-26: cả 6 file ở đó giống bản gốc (repo `Agent`, commit `c7742db`). Blocker còn lại: agent lịch đã có code nhưng chưa deploy lên Supabase/Cloudflare (chờ user, `TASK_STATE.md` của repo `Agent`).
- Đã commit + push 2026-12-11 (`eb5235f`..`37f1be4`).

## Remaining
Danh sách trình user 2026-12-26. Việc chưa có "user duyệt" thì hỏi trước khi làm.

| # | Việc | Ai làm | Ghi chú |
|---|---|---|---|
| 1 | ~~Study Planner, Weekly Review báo lý do khi AI lỗi~~ | Agent | Code xong 2026-12-26 (task 16) |
| 2 | ~~Mã hoá key AI trên máy~~ | Agent | Code xong 2026-12-26 (task 17) |
| 3 | ~~Báo rõ khi quét nhầm QR của app agent~~ | Agent | Code xong 2026-12-26 (task 18) |
| 4 | Dọn dòng đã xoá mềm lâu ngày | Agent | User chốt giữ bao nhiêu ngày; đợi đồng bộ chạy thật |
| 5 | ~~Thử báo lỗi khi key sai trên Samsung (task 15, 16)~~ | Agent + user | Đạt 2026-12-27 bằng key giả: chat, bảng key, Study Planner, Weekly Review, ô hỏi thêm, tự chuyển sang Groq |
| 6 | Khởi động lại máy xem chuông còn kêu (task 4) | User | Samsung rồi Redmi; `docs/testing-acceptance.md` mục 11 |
| 7 | Tick từ widget, nút "Hoàn thành" ở màn sự kiện quan trọng (task 14); các ca test tay còn lại: AI, Study Planner, Weekly Review, nhắc việc | User | `docs/testing-acceptance.md` |
| 8 | Nối agent lịch thật: user tạo project Supabase (Singapore), chạy SQL `0001`-`0005`, nhập secret; deploy; sao lưu lịch, quét QR, nghiệm thu doc 14 mục 10 | User, rồi agent ở repo `Agent` | Đã deploy, đồng bộ lịch đạt trên Samsung 2026-12-28; còn nghiệm thu `stays`. Các bước ở `TASK_STATE.md` của repo `Agent` |
| 9 | Xoá và tạo lại key Groq từng lộ trong chat | User | Chưa rõ đã làm chưa (`docs/archive/TEMP_AI_FIX_NOTES.md`) |
| 10 | Để sau: chuẩn bị phát hành (`docs/deployment.md`), bản web, sự kiện lặp | Chưa định | Sự kiện lặp hoãn theo doc 13 mục 3.6 |

Lưu ý máy: ổ C gần đầy (khoảng 0,9 GB trống, 2026-12-26) làm test trượt hàng loạt với lỗi `not enough space` / `UnsatisfiedLinkError`; đó không phải lỗi code. Nếu sau đó Gradle báo `Java heap space`, xoá `app/build/test-results/testDebugUnitTest/binary/*.bin` bị ghi dở.

## Source of truth
Code, migration và cấu hình là chuẩn; riêng phần agent con thì `docs/agent-chinh/` là chuẩn (`AGENTS.md` mục 1b). Sau mỗi task cập nhật file này.
