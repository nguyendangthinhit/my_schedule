---
title: Sửa app trước khi nối với agent lịch
status: xong, chưa cài lên máy
created: 2026-12-24
tags: [sync, calendar-agent]
---

# Sửa app trước khi nối với agent lịch

Bối cảnh: repo `Agent` bắt đầu viết agent lịch (server) theo doc 12, 13, 14. Đã so mã đồng bộ của app (`sync/`, commit `b0c5206`) với hợp đồng đó. Đường dẫn, tên trường, con trỏ, mã 401/429/5xx, mã QR, 10 danh mục mặc định: **khớp, không cần sửa**. Lúc đầu thấy hai chỗ cần sửa (mục 1, 2); review độc lập cùng ngày tìm thêm mục 3-8, đều là lỗi có từ trước.

## 1. Sự kiện từ 23 giờ trở đi bị server từ chối

- Khi giờ kết thúc không sau giờ bắt đầu, `AddEventScreen` tự đặt kết thúc = bắt đầu + 1 giờ. Bắt đầu 23:30 thì kết thúc 00:30 **hôm sau**. `AIStudyPlannerScreen` (+2 giờ, từ 22:00) và `AISuggestedScheduleItem` (+1 giờ) cũng vậy.
- `ScheduleViewModel.toEntity()` chỉ lưu `HH:mm`, nên Room có `start_time=23:30`, `end_time=00:30` cùng một ngày. Server trả `rejected` (doc 14 mục 3.1: giờ kết thúc trước giờ bắt đầu); mở lại trong app cũng thấy kết thúc trước bắt đầu.
- Sửa: sự kiện chỉ nằm trong một ngày (doc 13), nên kết thúc được cắt về `23:59`. Áp dụng lúc lưu, và lúc đẩy lên để sự kiện cũ đã lưu sai cũng lên được.

## 2. Mốc nhắc và dấu hoàn thành bị kẹt sau khi sự kiện từng bị từ chối

- Sự kiện bị từ chối thì các dòng con (`reminders`, `event_completions`) cũng bị từ chối vì chưa có dòng cha. App không gửi lại dòng bị từ chối cho tới khi chính dòng đó đổi `updated_at`.
- Người dùng sửa sự kiện, sự kiện lên được, nhưng dấu hoàn thành không đổi `updated_at` nên **không bao giờ lên**. Tương tự với sự kiện thuộc danh mục từng bị từ chối.
- Sửa: server trả mã lỗi `parent_missing` cho trường hợp này. Mỗi lần đồng bộ, app bỏ dấu từ chối có mã đó để gửi lại. Lỗi khác vẫn giữ như cũ.

## 3. Bấm hoàn thành hoặc sửa sự kiện làm mốc nhắc về 15 phút
- Màn hình không đọc mốc nhắc đã lưu nên luôn coi là 15 phút, rồi ghi đè 15 phút và xoá mốc cũ. Đồng bộ sẽ đưa lỗi này sang mọi máy.
- Sửa: đọc mốc nhắc từ Room; bấm hoàn thành chỉ đổi cột hoàn thành (`EventRepository.setEventCompletion`), không gán giờ 00:00-23:59 cho sự kiện không ghi giờ.

## 4. Đồng hồ điện thoại chậm thì sửa/xoá bị hoàn tác
- Dòng vừa kéo về mang giờ server; sửa ngay bằng giờ máy chậm hơn thì server coi là bản cũ. Sửa: `updated_at` của mọi lần ghi luôn lớn hơn bản đang có (`stampAfter`, `ScheduleDao`).

## 5. Database phía server làm mới thì lịch cũ chỉ còn trên điện thoại
- Dòng đã đẩy không bao giờ được gửi lại. Sửa: mỗi lần quét QR, gửi lại hết; lịch mẫu cũ chưa động tới vẫn chỉ ở máy.

## 6. Dấu hoàn thành đã bỏ tick từ trước Room v4 lên server thành "đã hoàn thành"
- Sửa: gửi như đã xoá mềm.

## 7. Lỗi SQLite tạm thời (đầy bộ nhớ) làm mất dòng đang kéo
- Trước đây bị coi là dòng hỏng rồi bỏ qua. Sửa: chỉ bỏ qua khi vi phạm ràng buộc, lỗi khác thì dừng và kéo lại. Chưa có test (khó giả lập).

## 8. Mốc nhắc của lịch mẫu cũ bị gửi rồi bị từ chối mãi
- Sửa cùng mục 5.

## Không sửa, chỉ ghi lại
- Cột lặp (`repeat_*`) không đồng bộ (doc 13 hoãn). Hiện app không có màn hình nào tạo sự kiện lặp nên chưa ảnh hưởng.
- `AGENTS.md` mục 1b còn ghi kênh Zalo và "doc đồng bộ chưa viết": chỉ user sửa file này.

## File
- `util/EventTimeRules.kt` (mới), `data/EventRepository.kt`, `data/dao/ScheduleDao.kt`, `models/Event.kt`, `viewmodel/ScheduleViewModel.kt`, `sync/SyncRowMappers.kt`, `sync/SyncDao.kt`, `sync/SyncEngine.kt`, test.

## Đạt khi
- [x] Test tái hiện các lỗi 1-6 và 8 trượt trên mã cũ, qua trên mã mới.
- [x] Toàn bộ `testDebugUnitTest` qua.
- [x] Doc 14 ở repo `Agent` ghi mã `parent_missing`, bản sao ở `docs/agent-chinh/` được cập nhật.

Lưu ý: sửa ở bản clone `D:\py\git\Agent\my_schedule` theo yêu cầu của user ngày 2026-12-24 (ngoại lệ của D-19). Bản chính ở ổ C cần kéo về sau khi đẩy.
