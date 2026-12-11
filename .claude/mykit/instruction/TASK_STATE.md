# TASK_STATE

## Current task
**4. Đặt lại chuông nhắc sau khi khởi động lại máy / cập nhật app** — code xong, build/test tự động qua, CHƯA cài lên máy (điện thoại mất kết nối adb 2026-11-21), chờ test tay. User duyệt "vá luôn".
- Máy đích thật: **Redmi K60 Ultra ROM nội địa** (HyperOS/MIUI, không có Google Play Services). Samsung SM-A325F (Android 13) chỉ để test. Code đúng cho cả hai: AlarmManager chuẩn AOSP, không phụ thuộc Google Play Services.
- Làm gì: `util/BootReceiver.kt` (nhận `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `QUICKBOOT_POWERON` của Xiaomi/HTC → `rescheduleAllAlarmsAndRefreshWidgets` qua `goAsync()`); manifest thêm quyền `RECEIVE_BOOT_COMPLETED` + receiver (`exported=false`); `util/BootReceiverTest.kt` (2 test Robolectric); doc: `deployment.md` mục 2b (cấu hình HyperOS/MIUI), `testing-acceptance.md` mục 11, user-workflow, architecture, DECISIONS, ISSUES.
- Đã kiểm chứng: `testDebugUnitTest` 48 test, 0 lỗi. Test chính: manifest đăng ký đủ 4 action; `BOOT_COMPLETED` đặt lại chuông của sự kiện tương lai từ Room.
- Chưa kiểm chứng: `installDebug`; khởi động lại máy thật trên Samsung; **toàn bộ hành vi trên Redmi** (đặc biệt chặn "Tự khởi động" của HyperOS/MIUI: các điều kiện ghi ở deployment.md 2b là hiểu biết chung, chưa thử trên máy thật). Receiver `exported=false` nhận được broadcast hệ thống theo tài liệu Android nhưng chưa thử trên máy.
- Cần user: cắm lại Samsung để cài; test khởi động lại trên Samsung rồi Redmi (`testing-acceptance.md` mục 11).
- Chưa làm, ngoài phạm vi: nút trong app mở thẳng màn hình "Tự khởi động" của Xiaomi; đặt lại chuông khi đổi múi giờ/đổi giờ hệ thống.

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
- Blocker: code đồng bộ chờ doc `calendar-sync-my-schedule.md` (agent lịch chưa có đặc tả API).
- Thay đổi chưa commit (code và doc của 3 task trên).

## Remaining
| Mục | Việc | Ghi chú |
|---|---|---|
| Commit | Tách commit theo task (Room v6, hàng rào AI, doc/kit) | Chỉ khi user yêu cầu |
| Chuông sau khi khởi động lại máy | Thêm receiver `BOOT_COMPLETED` (ISSUES.md) | Ảnh hưởng sự kiện quan trọng; gợi ý làm kế tiếp |
| Rủi ro bảo mật nhỏ | Tắt log BODY Groq, bỏ log 4 ký tự key, gỡ Firebase không dùng, chặn `SampleDataSeeder` vào dữ liệu thật | Độc lập, từng việc nhỏ |
| Đồng bộ với agent lịch | Đổi tên `start_date`→`date`, cột `boards` snake_case, thêm `user_id`/`server_updated_at`, code sync | Chờ doc API; chờ user chốt `reminder_note` vs `description`, múi giờ, `user_id` |
| Test tay còn lại | AI (failover, copy tin nhắn), Study Planner, Weekly Review, widget, nhắc việc... (`docs/testing-acceptance.md`) | Chưa làm |

## Source of truth
Code, migration và cấu hình là chuẩn; riêng phần agent con thì `docs/agent-chinh/` là chuẩn (`AGENTS.md` mục 1b). Sau mỗi task cập nhật file này.
