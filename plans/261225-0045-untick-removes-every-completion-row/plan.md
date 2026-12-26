---
title: Bỏ đánh dấu hoàn thành phải xoá mọi dòng hoàn thành của ngày đó
status: xong 2026-12-26
created: 2026-12-25
tags: [sync, completion]
---

# Bỏ đánh dấu hoàn thành phải xoá mọi dòng hoàn thành của ngày đó

**Trước khi sửa:** `git pull`. Phải có commit `c7c3323`; 8 lỗi trong `plans/261224-1720-fix-sync-before-calendar-agent/plan.md` đã sửa xong ở đó, không làm lại.

Tìm thấy khi rà soát công cụ `complete_event` của agent lịch (repo `Agent`, `calendar-agent/`). Phía server đã kiểm bằng test thử; phía app mới đọc mã, chưa chạy.

## Lỗi

1. Agent chính đánh dấu xong một sự kiện: server tạo một dòng `event_completions` cho sự kiện và ngày đó.
2. App chưa kịp đồng bộ, người dùng cũng bấm hoàn thành: app tạo dòng thứ hai với `id` khác.
3. Đồng bộ xong, Room có **hai dòng còn sống** cho cùng `event_id` + `occurrence_date`.
4. Người dùng bỏ đánh dấu: `getCompletionIncludeDeleted` có `LIMIT 1` nên app chỉ xoá mềm một dòng. Dòng kia vẫn sống.

Kết quả: `events.is_completed` là false nhưng widget (`WidgetDataHelper.kt`, `completionMap`) và thống kê (`AnalyticsEngine.kt`, `completedDateSet`) vẫn hiện là đã xong.

`LIMIT 1` không có `ORDER BY`, nên khi có một dòng đã xoá và một dòng còn sống, app có thể chọn nhầm dòng đã xoá.

## Cần sửa

File: `data/dao/ScheduleDao.kt`, `data/EventRepository.kt`.

1. Thêm câu lệnh DAO xoá mềm mọi dòng còn sống của một sự kiện trong một ngày. Viết giống `softDeleteCompletionsForEvent`, thêm `AND occurrence_date = :date`; giữ `dirty = 1` và `updated_at = MAX(:now, updated_at + 1)`.
2. `setCompletion(..., false)` và nhánh bỏ đánh dấu của `toggleCompletion` dùng câu lệnh đó thay cho việc sửa một dòng.
3. `getCompletionIncludeDeleted`: ưu tiên dòng còn sống (`ORDER BY deleted_at IS NOT NULL, id`), để đánh dấu lại không làm sống thêm dòng thứ hai.

Không cần đổi schema Room, migration hay API đồng bộ. Không thêm ràng buộc duy nhất cho (`event_id`, `occurrence_date`): dòng kéo từ server về sẽ vi phạm và bị bỏ qua.

## Đạt khi

- [x] Test: hai dòng còn sống cùng sự kiện và ngày, bỏ đánh dấu bằng `setCompletion` → cả hai có `deleted_at`, `dirty = 1`, `updated_at` tăng. Test này phải trượt trên mã cũ.
- [x] Test tương tự với `toggleCompletion`.
- [x] Test: một dòng đã xoá và một dòng còn sống, đánh dấu lại → vẫn chỉ một dòng còn sống.
- [x] Dòng hoàn thành của ngày khác không bị đụng tới.
- [x] Toàn bộ `testDebugUnitTest` qua.
