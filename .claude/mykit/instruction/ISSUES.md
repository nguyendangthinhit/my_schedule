# ISSUES

Persistent project-level problems. Task progress lives in TASK_STATE.md.

## Open

### Lệch tài liệu và code: `project_state.md` (2026-11-20)
- `project_state.md` (gốc repo, nay ở `docs/archive/project-state-old.md`) ghi Room v3, Groq Llama 3.3 70B/Mixtral, "bảo mật tuyệt đối trên thiết bị"; code: `AppDatabase.kt:20` v4, `GroqApiService.kt:55-56` GPT-OSS.
- **Đã xử lý 2026-11-20:** `project_state.md` → `docs/archive/project-state-old.md`, `TEMP_AI_FIX_NOTES.md` → `docs/archive/`. `ADB_DEPLOY_NOTES.md`, `AI_CHAT_TEST_NOTES.md` đã gộp vào `docs/deployment.md`, `docs/testing-acceptance.md` và xóa (2026-11-20). `README.md` viết lại 2026-12-12.

### ~~Dữ liệu có thể bị xóa sạch khi migration lỗi~~ — đã xử lý 2026-11-21
- Đã bỏ `fallbackToDestructiveMigration`. Hệ quả mới: thiếu migration thì app crash khi mở DB; mọi đổi schema phải có migration + test.

### Bảo mật key và log (2026-11-20)
- ~~Key Gemini/Groq lưu dạng thô~~ — đã xử lý 2026-12-26: mã hoá bằng Keystore (`util/AiKeyVault.kt`), chạy đúng trên Samsung, chưa thử Redmi. Còn lại: Gemini gửi key qua query `key=` (`network/GeminiApiService.kt:60`).
- ~~Log BODY và log tiền tố key~~ — đã xử lý 2026-12-11: Gemini không log HTTP (key nằm trong URL), Groq và ngày lễ chỉ log BASIC, bỏ mọi log tiền tố key (`AiConfigHelper`, `AIChatViewModel`).
- `allowBackup="true"`, chưa đọc `xml/backup_rules`.

### ~~Dependency Firebase không dùng~~ — đã gỡ 2026-12-11
- Gỡ `firebase.*` và plugin `google.services` khỏi Gradle và `libs.versions.toml`.

### ~~Dữ liệu mẫu nạp vào DB thật~~ — đã xử lý 2026-12-11
- Cài đặt mới không còn nạp lịch mẫu tháng 8/2026. Máy đã nạp từ trước vẫn còn các sự kiện đó (không tự xoá dữ liệu); người dùng tự xoá nếu muốn.

### Chuông báo sau khi khởi động lại máy (2026-11-20)
- Đã vá 2026-11-21 (`util/BootReceiver.kt`, test tự động qua). Chưa test trên máy thật khởi động lại; **chưa test trên Redmi K60 Ultra (máy dùng thật, HyperOS/MIUI nội địa)**: ROM này chặn receiver nếu app chưa bật "Tự khởi động" (`docs/deployment.md` mục 2b).

### Hàng rào AI: đã vá và user test tay đạt 2026-11-21
- Đã làm (`viewmodel/AiProposalChecker.kt`, `AIChatViewModel.kt`, `AIScreen.kt`): báo mã xóa không khớp; cảnh báo trùng/đụng giờ khi thêm (trùng hệt thì bỏ tick sẵn); cảnh báo khi AI thiếu/sai ngày-giờ-tên; bỏ việc tự bịa lịch mẫu khi AI đã trả lời, lịch mẫu lúc AI lỗi có nhãn và không tick sẵn; thêm 25 test.
- Còn lại: chưa kiểm tra lại lịch ngay lúc bấm "thêm" (chỉ kiểm lúc AI trả lời); người dùng vẫn tự tích được mục bị cảnh báo (chủ ý, không chặn cứng); AI vẫn có thể viết "đã cập nhật lịch" dù chỉ đề xuất (user chấp nhận, không cần xử lý gấp).
- `ExampleRobolectricTest`, `WelcomeScreenScreenshotTest` fail ngắt quãng `FileSystemAlreadyExistsException` sau khi biên dịch lại; chạy lại thì pass.

### ~~Phân loại lỗi AI che lỗi thật~~ — đã xử lý 2026-12-26
- Thay bằng `util/AiErrorClassifier.kt`; Study Planner, Weekly Review cũng báo lý do.

### Test tự động mỏng (2026-11-20)
- Chỉ có test cho migration, xóa mềm, chuỗi AI, parse dán. 3 file test mẫu template. Không CI. `androidTest` chưa rà. Thay đổi AI chưa test trên máy thật.

### Tồn đọng nhỏ
- Giao diện tối: thẻ "Gợi ý cho tuần tới" ở Weekly Review nền trắng cố định nhưng chữ theo theme, tiêu đề gần như không thấy (`AIWeeklyReviewScreen.kt:563`, thấy trên Samsung 2026-12-27). Các thẻ dùng nền sáng cố định khác cùng file (dòng 371, 419, 474) chưa rà.
- Hai thư mục `viewmodel/` và `viewmodels/`.
- File UI vượt xa 200 dòng (`CalendarScreen.kt` 2891, `AIStudyPlannerScreen.kt` 2341).
- Tên cột `boards` camelCase lệch snake_case.
- `WelcomeScreen.kt:81` nút đăng nhập `TODO`; route `welcome` không còn là start destination.
- Chưa xóa mềm dọn dẹp (purge) bản ghi đã xóa.
- Chưa có phiên bản web (`note.txt`).
- Sự kiện quan trọng: user test tay đạt 2026-11-21 (Android 13); chưa thử Android 14+ cấp quyền toàn màn hình; thẻ chọn lịch của AI chưa có nút bật/tắt cờ; sự kiện lặp và widget chưa hiển thị dấu quan trọng; `ImportantEventActivity` chưa có test tự động.
