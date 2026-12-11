# Plan: seeder fix + Room v7 + calendar sync engine

Spec: `docs/agent-chinh/calendar-sync-my-schedule.md` (doc 14), `calendar-data-model.md` (doc 13) mục 2, 3.6.
User duyệt 2026-12-11 ("làm việc số 2, làm luôn việc số 3").

| Phase | Việc | Trạng thái |
|---|---|---|
| 1 | Seeder (doc 14 mục 6): 10 danh mục `updated_at=0`, `dirty=0`; lịch mẫu chỉ cục bộ; bỏ vòng xoá trùng | done |
| 2 | Room v7: `events.start_date`→`date`, cột `boards` snake_case (AutoMigration + RenameColumn); bảng `sync_rejections` (dấu dòng `rejected`) | done |
| 3 | Sync: `sync/` (API Retrofit, DAO, mapper Map↔entity, engine push→pull, cursor DataStore, token Keystore, WorkManager 15', debounce sau khi ghi, chạy khi mở app) | done |
| 4 | Test: migration 6→7 giữ dữ liệu + reminders; seeder; engine với MockWebServer (applied/stale/rejected, pull phân trang, xung đột, idempotent, 401, 5xx, chưa có token) | done |
| 5 | Review, doc, state files, commit, push | done |

## Quyết định khi viết mã (doc để ngỏ)
- Dấu `rejected`: bảng riêng `sync_rejections(table_name,row_id,updated_at,error)`; dòng bị bỏ qua khi push cho đến khi `updated_at` đổi (người dùng sửa lại) → không phải sửa mọi đường ghi.
- `user_id`, `server_updated_at` không thêm vào Room: doc 13 mục 2 ghi chỉ có ở Supabase; server đặt.
- `has_reminder` (cột hoãn, chỉ cục bộ): sự kiện mới kéo về chưa hoàn thành → `true` (chuông mặc định 15'), để sự kiện agent tạo qua MCP vẫn kêu (doc 14 mục 10 ca 3).
- `/status` trả giờ server: giả định trường `server_time` (epoch ms) — doc chưa nêu tên.

## Ngoài phạm vi (bước sau)
- Màn Cài đặt: quét QR kết nối, "Đồng bộ ngay", trạng thái, cảnh báo lệch giờ.
- Agent lịch (server) chưa có: chỉ test bằng server giả.
