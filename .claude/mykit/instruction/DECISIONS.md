# DECISIONS

Nhật ký quyết định, chỉ thêm vào cuối. Quyết định bên dưới có bằng chứng từ git/tài liệu; chỗ nào không rõ lý do thì ghi rõ.

## 2026-11-05 — Thay model Groq bị gỡ bằng GPT-OSS
- **Bối cảnh:** `llama-3.3-70b-versatile`, `llama-3.1-8b-instant` trả 404, `mixtral-8x7b-32768` bị `model_decommissioned`.
- **Quyết định:** Groq mặc định `openai/gpt-oss-120b`, phụ `openai/gpt-oss-20b`; thêm chuỗi model Gemini dự phòng; khi lỗi giữ lỗi gốc của nhà cung cấp được chọn.
- **Lý do:** test 35 buổi: gpt-oss-120b 35/35 ~10s; qwen không trả JSON nên loại (`TEMP_AI_FIX_NOTES.md`).
- **Hệ quả:** phải kiểm tra lại danh sách model định kỳ. Commit `2b483c9`.

## 2026-11-05 — AI chỉ đề xuất, người dùng xác nhận mới xóa/ghi
- **Quyết định:** AI đề xuất xóa bằng khối `delete_json`, app hiện thẻ xác nhận; thêm lịch qua thẻ chọn.
- **Lý do:** bản cũ báo "đã xóa" nhưng không có quyền xóa và thêm trùng 35 lịch (ghi chú test 2026-11-05, đã gộp vào `docs/testing-acceptance.md` và `docs/user-workflow.md`).
- **Hệ quả:** AI chỉ thấy lịch từ 14 ngày trước, tối đa 200 mục, mã E# đổi theo lượt.

## 2026-11-17 — Room v4: UUID, xóa mềm, cờ dirty (chuẩn bị sync)
- **Quyết định:** `id` UUID String, thêm `updated_at`, `deleted_at`, `dirty`; ghi tập trung qua `EventRepository`; 10 danh mục mặc định có UUID cố định (`DefaultBoards.kt`).
- **Lý do:** hai nơi cùng tạo bản ghi không được trùng id; thiết bị khác phải biết bản ghi bị xóa (`my-schedule-sync-app-tasks.md`). Commit `4197013` theo dõi schema v4.
- **Hệ quả:** sync Supabase chưa có; `fallbackToDestructiveMigration(true)` vẫn còn (lý do giữ: chưa rõ, cần user xác nhận).

## 2026-11-20 — Tự đổi model và provider khi chạm giới hạn
- **Quyết định:** commit `4bc2bc2` "auto-switch AI model and provider on limit". Lý do chi tiết: chưa rõ, cần user xác nhận.

## 2026-11-20 — Tên cột chuẩn là snake_case
- **Quyết định (user):** dự án mới dùng snake_case; code cũ (`boards` camelCase) chưa đổi.
- **Hệ quả:** khi tạo bảng Supabase và viết lại schema phải đổi `boards`.

## 2026-11-20 — Viết lại doc theo dự án cũ trước, rồi mới viết doc/code dự án mới
- **Quyết định (user):** `docs/*` hiện tại mô tả app cũ; doc mới và code mới làm sau.
- **Hệ quả:** hướng dự án mới (Supabase, agent, bản web, popup nổi sự kiện quan trọng) mới là ý tưởng trong `note.txt`, chưa phải quyết định.

## 2026-11-20 — Sự kiện quan trọng: cờ trên từng sự kiện, thông báo nổi + toàn màn hình
- **Bối cảnh:** `note.txt`: sự kiện được đánh dấu quan trọng phải nổi lên ngoài màn hình, chấp nhận thông báo bên ngoài.
- **Quyết định (user):** thêm `events.is_important` (Room v5); thông báo kênh riêng `schedule_event_channel_important`, heads-up + `setFullScreenIntent` mở `ImportantEventActivity`; luôn kêu và rung kể cả khi tắt chuông trong Cài đặt (vẫn tôn trọng công tắc tổng "bật thông báo"); làm gọn, không qua plan/agent.
- **Lý do:** cờ theo từng sự kiện linh hoạt hơn theo danh mục hay theo mức nhắc; full-screen intent là cách Android cho phép nổi lên khi khóa máy mà không cần quyền overlay (nhạy cảm, bị Google Play hạn chế).
- **Hệ quả:** chỉ có tác dụng khi sự kiện bật nhắc (`has_reminder`). Khi đang dùng máy, Android chỉ hiện banner. Android 14+ có thể phải cấp quyền toàn màn hình (app mở Cài đặt khi bật công tắc). Kênh thông báo đã tạo không đổi được mức ưu tiên nên dùng kênh mới. AI đặt cờ qua `important` trong `schedule_json` (chưa có nút chỉnh trên thẻ chọn lịch). Cột chưa sync vì chưa có sync.

## 2026-11-21 — Room v6: thêm cột theo đích agent con, bỏ destructive migration
- **Bối cảnh:** `docs/agent-chinh/calendar-data-model.md` mục 3.6 là chuẩn; app viết lại theo doc.
- **Quyết định (user duyệt "làm bước 1"):** thêm `events.location`, `reminder_note`, `source` (mặc định `app`), `external_id` + unique index (`source`,`external_id`); bỏ `fallbackToDestructiveMigration`. **Hoãn** đổi tên `start_date`→`date` và cột `boards` sang snake_case đến khi làm sync.
- **Lý do:** thêm cột an toàn, không đụng ~38 câu `@Query`; đổi tên có rủi ro cao mà chưa có sync để hưởng lợi.
- **Hệ quả:** migration thiếu/lỗi giờ làm app báo lỗi thay vì xóa dữ liệu. UI chưa dùng 4 cột mới. Còn mở: `reminder_note` giữ hay gộp `description` (mục 3.6). Chưa thêm `user_id`, `server_updated_at` (làm khi sync).

## 2026-11-21 — Vá hàng rào chống AI tự ý/hallucinate khi thêm-sửa-xóa lịch
- **Bối cảnh:** user hỏi app có cơ chế chặn AI tự làm không; rà soát thấy xóa có thẻ xác nhận, nhưng còn 5 lỗ hổng (lịch mẫu tự bịa, không kiểm trùng/đụng giờ, ngày-giờ mặc định im lặng, mã xóa sai bị nuốt, thiếu test). User chốt "vá các lỗi đó".
- **Quyết định:** gom kiểm tra vào `AiProposalChecker` (không ghi DB, chỉ cảnh báo/bỏ tick); lịch mẫu của app chỉ hiện khi AI lỗi, có nhãn và không tick sẵn; khi AI đã trả lời thì không bịa lịch mẫu; trùng hệt lịch có sẵn/trong lô bị bỏ tick sẵn, đụng giờ chỉ cảnh báo; lịch đang chờ xóa trong cùng câu trả lời không tính là trùng (sửa/dời).
- **Lý do:** giữ nguyên nguyên tắc "AI chỉ đề xuất, người dùng quyết"; không chặn cứng vì người dùng có thể chủ ý thêm lịch trùng giờ.
- **Hệ quả:** người dùng vẫn tự tích được mục bị cảnh báo; chưa kiểm lại lúc bấm thêm.

## 2026-11-21 — Máy dùng thật là Redmi K60 Ultra ROM nội địa; Samsung chỉ để test
- **Bối cảnh:** user nói app chính dùng trên Redmi K60 Ultra (ROM nội địa, HyperOS/MIUI, không có Google Play Services); Samsung SM-A325F chỉ để test.
- **Quyết định (user):** mọi tính năng phải đúng cho cả hai máy. Không phụ thuộc Google Play Services/FCM; chuông dùng AlarmManager chuẩn AOSP.
- **Hệ quả:** thêm `BootReceiver` (BOOT_COMPLETED, MY_PACKAGE_REPLACED, QUICKBOOT_POWERON) đặt lại chuông; HyperOS/MIUI cần user bật "Tự khởi động", pin "Không hạn chế" (ghi ở `docs/deployment.md` mục 2b). Hành vi trên Redmi chỉ test được khi user cầm máy thật; mọi kết luận về MIUI trong doc là hiểu biết chung, chưa kiểm chứng. Nên cân nhắc gỡ dependency Firebase (vốn cần Google Play Services). AI Gemini/Groq có thể bị chặn mạng ở Trung Quốc: chưa xét.

## 2026-11-20 — App là thành phần con của hệ thống Agent (ghi bổ sung 2026-12-11)
- **Bối cảnh:** user thêm `AGENTS.md` mục 1b; hệ thống Agent ở repo chính `D:\py\git\Agent`.
- **Quyết định (user):** app nhận lịch agent chính đã ghi (qua agent lịch, Supabase) về Room và đẩy sửa/dời/xoá mềm của người dùng lên. Chỉ nói chuyện với API đồng bộ của agent lịch; không giữ khoá Supabase (D-08), không mở cổng chờ kết nối. `docs/agent-chinh/` là chuẩn cho phần này, code sửa theo doc; bản gốc doc nằm ở repo chính, không sửa tại đây.
- **Hệ quả:** thay quyết định 2026-11-20 "doc mới và code mới làm sau" cho phần agent con. `my-schedule-sync-app-tasks.md` (nối thẳng Supabase) lỗi thời. `.agents/`, `.codex/` không đưa lên git của app (user tự copy sang repo chính).
