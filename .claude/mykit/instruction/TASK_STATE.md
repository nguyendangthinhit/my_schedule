# TASK_STATE

## Current task
**12. Sửa app trước khi nối với agent lịch** — code xong 2026-12-24 (user yêu cầu từ repo `Agent`, sửa ở bản clone ổ D). Plan: `plans/261224-1720-fix-sync-before-calendar-agent/plan.md`.
- Sự kiện từ 23 giờ trở đi lưu `end_time` nhỏ hơn `start_time` (23:30-00:30) nên agent lịch sẽ từ chối. Nay cắt về `23:59` lúc lưu và lúc đẩy (`util/EventTimeRules.kt`).
- Mốc nhắc, dấu hoàn thành bị từ chối vì thiếu dòng cha thì kẹt mãi. Nay dòng có mã `parent_missing` được gửi lại mỗi lần đồng bộ (`SyncDao.clearParentMissingRejections`).
- Review tìm thêm lỗi có từ trước, đã sửa: bấm hoàn thành/sửa sự kiện làm mốc nhắc về 15 phút; đồng hồ máy chậm thì sửa/xoá bị hoàn tác; quét QR nay gửi lại toàn bộ lịch; dấu hoàn thành đã bỏ tick từ trước v4; lỗi SQLite tạm thời làm mất dòng kéo về.
- Kiểm chứng: 7 test mới trượt trên mã cũ, qua trên mã mới; toàn bộ `testDebugUnitTest` qua (93 test trong mã nguồn). Chưa cài lên máy.
- Bản ổ C chưa có thay đổi này; ở đó có 1 commit chưa đẩy (`514786f`) nên cần gộp khi kéo về.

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
- Doc đồng bộ `calendar-sync-my-schedule.md` đã có và đã duyệt (2026-11-23) ở repo chính `D:\py\git\Agent\docs/`, nhưng **chưa copy vào `docs/agent-chinh/`** (kiểm 2026-12-11). `system-architecture.md`, `glossary-and-decisions.md` ở đây cũng cũ hơn bản gốc (D-20, D-23). Blocker còn lại: agent lịch chưa có code (Pha 3 repo chính, chưa bắt đầu).
- Đã commit + push 2026-12-11 (`eb5235f`..`37f1be4`).

## Remaining
| Mục | Việc | Ghi chú |
|---|---|---|
| Chuông sau khi khởi động lại máy | Code xong (task 4); còn test khởi động lại trên Samsung và Redmi | Cần user |
| Còn mở ở repo chính | `user_id` (doc 13, 14); cách lưu cảnh báo trùng giờ (doc 13) | Doc 12/13/14 đã ghi D-24 (commit `ce28685`, 2026-12-11), mục báo cập nhật doc đã xong |
| Test tay còn lại | AI (failover, copy tin nhắn), Study Planner, Weekly Review, widget, nhắc việc... (`docs/testing-acceptance.md`) | Chưa làm |

## Source of truth
Code, migration và cấu hình là chuẩn; riêng phần agent con thì `docs/agent-chinh/` là chuẩn (`AGENTS.md` mục 1b). Sau mỗi task cập nhật file này.
