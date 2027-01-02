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

## 2026-12-11 — Room v7 và code đồng bộ phía app (doc 14)
- **Bối cảnh:** doc `calendar-sync-my-schedule.md` đã duyệt ở repo chính, copy sang `docs/agent-chinh/`. User duyệt làm seeder (mục 6), Room v7 và code đồng bộ.
- **Quyết định (agent chọn ở chỗ doc để ngỏ, chờ user/repo chính xác nhận):**
  - Dấu dòng `rejected`: bảng cục bộ `sync_rejections`; dòng không gửi lại cho đến khi `updated_at` đổi.
  - Không thêm `user_id`, `server_updated_at` vào Room (doc 13 mục 2: chỉ có ở Supabase).
  - Đổi tên cột bằng AutoMigration của Room (dựng lại bảng; minSdk 28 không có RENAME COLUMN); giữ tên thuộc tính Kotlin `startDate`.
  - Sự kiện mới kéo về chưa hoàn thành được bật `has_reminder` (chuông mặc định 15 phút), vì công cụ MCP không có mốc nhắc mà doc 14 mục 10 ca 3 đòi chuông kêu.
  - `/status`: giả định trường `server_time` (epoch ms).
  - Lịch mẫu tháng 8/2026 chỉ cục bộ (`dirty=0`); bỏ vòng tự xoá sự kiện trùng khi khởi động (sẽ xoá mềm sự kiện thật kéo về).
  - Token lưu bằng khoá AES-GCM trong Android Keystore, không thêm thư viện.
- **Hệ quả:** cần repo chính chốt tên trường `/status`, quy ước `has_reminder`, múi giờ. Màn quét QR làm ở task sau.
- **Bổ sung sau review (2026-12-11):** bỏ việc `ScheduleViewModel` tự tạo lại danh mục mặc định (chỉ `AppDatabase` tạo). Bản nâng từ v6: danh mục mặc định chưa bị sửa và lịch mẫu còn nguyên được đặt về không-đẩy trong migration 6→7; danh mục mặc định đã sửa vẫn được đẩy lên.
- **User chốt (2026-12-11):** `/sync/v1/status` trả giờ server ở trường `server_time` (epoch ms). Cần cập nhật doc 14 mục 3.3 ở repo chính.
- **User chốt (2026-12-11):** (a) sự kiện mới kéo về chưa hoàn thành mặc định bật chuông (`has_reminder` không đồng bộ; chấp nhận lệch khi dùng nhiều máy/cài lại). (b) Múi giờ: mọi `date`/`start_time`/`end_time` là giờ Việt Nam (Asia/Ho_Chi_Minh); agent chính đổi giờ nguồn ngoài (ví dụ giờ Pháp) sang giờ VN trước khi ghi; app giữ nguyên cách lưu. (c) Giữ riêng `description` (mô tả) và `reminder_note` (câu hiện trên chuông). Cả ba cần ghi vào doc 13/14 ở repo chính `D:\py\git\Agent`.

## 2026-12-11 — Chuông tính theo giờ Việt Nam; chuông ưu tiên `reminder_note`
- **Bối cảnh:** D-24 (doc 13 mục 3.1): ngày/giờ sự kiện là giờ Việt Nam. App đặt chuông theo múi giờ của máy; máy đặt giờ Pháp sẽ kêu lệch 5–6 tiếng.
- **Quyết định (user "sửa luôn"):** đổi giờ sự kiện sang thời điểm chuông bằng `DateUtils.EVENT_ZONE` (Asia/Ho_Chi_Minh). Khi đặt lại chuông, nội dung lấy `reminder_note` nếu có, không thì `description`.
- **Hệ quả:** các chỗ hiển thị "hôm nay"/giờ hiện tại trên giao diện vẫn theo múi giờ máy (chưa đổi); khi ở nước ngoài, lịch hiển thị theo giờ VN còn "hôm nay" theo giờ máy. Ô ghi chú trong màn thêm sự kiện vẫn lưu vào `description` (cột `reminder_note` hiện chỉ nhận từ agent).

## 2026-12-11 — Cả app chạy theo giờ Việt Nam; thời tiết theo vị trí máy
- **Bối cảnh:** sau quyết định chuông theo giờ VN, "hôm nay"/giờ hiện tại vẫn theo múi giờ máy. Thời tiết luôn lấy toạ độ Hà Nội (lúc mở app gọi không có context; quyền vị trí chỉ được xin khi bật lại công tắc), user đã chuyển về Đà Nẵng.
- **Quyết định (user yêu cầu):** (a) `MyApplication` đặt `TimeZone.setDefault(Asia/Ho_Chi_Minh)` cho cả tiến trình, đặt lại khi nhận `ACTION_TIMEZONE_CHANGED` (Android tự trả múi giờ tiến trình về múi giờ máy khi đổi). Chọn cách này thay vì sửa ~80 chỗ gọi `now()`. (b) Thời tiết dùng `LocationManager` của Android (không Google Play Services, chạy được trên Redmi ROM nội địa): vị trí đã biết < 30 phút → vị trí hiện tại (mạng rồi GPS, mỗi nguồn chờ 10 giây) → toạ độ lần trước → Đà Nẵng. Mở app xin quyền vị trí nếu đang bật thời tiết. Open-Meteo gọi với `timezone=Asia/Ho_Chi_Minh`.
- **Hệ quả:** mọi giờ hiển thị trong app là giờ VN kể cả khi ở nước ngoài. Thông báo hệ thống (giờ trên thanh trạng thái) vẫn theo máy.

## 2026-12-11 — Ngừng nạp lịch mẫu, gỡ Firebase, giảm log
- **Quyết định (user "làm luôn"):** cài đặt mới không nạp lịch mẫu tháng 8/2026 (có nội dung cá nhân, lẫn vào dữ liệu thật); không tự xoá lịch mẫu đã nạp trên máy cũ. Gỡ Firebase (không có code dùng). Gemini không log HTTP vì key nằm trong URL; Groq/ngày lễ log BASIC; không log bất kỳ phần nào của key.

## 2026-12-11 — Lưu lịch sử chat AI, nhiều cuộc chat
- **Bối cảnh:** chat AI chỉ giữ trong RAM (mất khi tắt app) và chỉ gửi kèm 10 tin gần nhất.
- **Quyết định (user chọn):** nhiều cuộc chat, lưu Room (bảng `ai_conversations`, `ai_chat_messages`, v8, chỉ cục bộ, không đồng bộ lên agent lịch); gửi kèm các tin gần nhất trong 8 000 ký tự, không tóm tắt (tránh thêm lượt gọi API); chỉ lưu chữ, không khôi phục thẻ thêm/xoá lịch (tránh thao tác theo đề xuất cũ). Tin báo lỗi không lưu. Không đổi cuộc chat khi AI đang trả lời.
- **Hệ quả:** nội dung chat (có thể chứa thông tin cá nhân) nằm trong DB của app; xoá cuộc chat là xoá hẳn.

## 2026-12-12 — Không đọc Gmail trong app
- **Bối cảnh:** user muốn app đọc thông tin từ nguồn khác như Gmail.
- **Quyết định (user chọn "giữ thiết kế"):** app không kết nối Gmail. Đọc Gmail/Slack... thuộc Calendar_Asisstant phía server (doc `system-architecture.md`, token OAuth không nằm trên điện thoại), sự kiện về app qua đồng bộ với `source` tương ứng. App chỉ hiện nhãn nguồn và giữ nguyên `source`/`external_id` khi người dùng sửa.
- **Hệ quả:** tính năng chỉ thấy được khi Calendar_Asisstant và agent lịch chạy (repo `Agent`).

## 2026-12-12 — Agent chính bỏ Zalo, thêm app agent qua relay (D-25, D-26 ở repo `Agent`)
- **Bối cảnh:** repo `Agent` chốt D-25 (bỏ kênh Zalo; kênh từ xa mới là app Android riêng của agent, nối với lõi trên laptop qua relay Cloudflare Workers) và D-26 (thiết kế kênh app). Chi tiết: `docs/agent-chinh/change-impact-d25-d26-on-my-schedule.md`.
- **Quyết định (user đồng ý):** `my_schedule` không đổi phần đồng bộ: doc 13, doc 14, API `/sync/v1`, QR token đồng bộ giữ nguyên. Đã copy bản mới của `glossary-and-decisions.md`, `system-architecture.md`, `calendar-agent-mcp-tools.md` và doc ảnh hưởng vào `docs/agent-chinh/`; sửa câu "Agent chính" trong `AGENTS.md` mục 1b.
- **Không làm:** không thêm gì về Zalo, không nối app vào relay hay dùng token relay, không gộp chat app agent vào trợ lý AI của app, không tự làm phần liên kết app agent ⇄ `my_schedule` (chờ đặc tả từ repo `Agent`).

## 2026-12-26 — Mã hoá key AI bằng Android Keystore
- **Bối cảnh:** key Gemini/Groq nằm dạng thô trong SharedPreferences; token đồng bộ đã mã hoá từ trước.
- **Quyết định (agent chọn khi làm việc user giao):** dùng chung bộ mã hoá AES-GCM + Keystore với token đồng bộ, không thêm thư viện. Key cũ tự chuyển khi mở app. Máy không mã hoá được thì không lưu key mới xuống máy (báo cho người dùng) thay vì lưu dạng thô.
- **Hệ quả:** khôi phục sao lưu sang máy khác, hoặc cài lại bản app cũ, thì phải nhập lại key.

## 2026-12-27 — Sao lưu Android: giữ lịch, bỏ key và token
- **Bối cảnh:** `allowBackup` bật, chưa loại trừ gì. Key AI và token mã hoá bằng khoá Keystore của máy nên sang máy khác không giải mã được.
- **Quyết định (user chọn):** vẫn sao lưu lịch, lịch sử chat AI và cài đặt; loại `gemini_ai_prefs`, `calendar_sync_credentials` và con trỏ đồng bộ `calendar_sync_state`, cả khi sao lưu đám mây lẫn chuyển máy.
- **Hệ quả:** khôi phục hoặc cài lại app thì phải nhập lại key AI, chọn lại model, quét lại QR. Lịch và chat vẫn lên bản sao lưu Google của người dùng.

## 2026-12-27 — Tắt sao lưu Android (thay quyết định ngay trên)
- **Bối cảnh:** user làm Supabase ngay trong ngày, bản ngoài điện thoại của lịch sẽ là agent lịch.
- **Quyết định (user chọn):** `allowBackup="false"`. Giữ danh sách loại key, token, con trỏ đồng bộ vì Android 12+ có thể vẫn chép dữ liệu khi chuyển máy trực tiếp.
- **Hệ quả:** trước khi nối đồng bộ, gỡ app hoặc mất máy là mất lịch. Lịch sử chat AI, thống kê, cài đặt không có bản dự phòng.

## 2026-12-30 — Nơi ở là bảng riêng, chỉ lưu trên máy trước
- **Bối cảnh:** user di chuyển giữa nhiều nơi, muốn lịch hiện nơi ở và AI không xếp họp sai nơi. Ý ban đầu là thêm một trường dữ liệu.
- **Quyết định (user đồng ý):** bảng `stays` theo chặng (nơi, từ, đến, màu) thay vì cột ở `events`, vì ngày trống lịch vẫn cần nơi ở và một ngày có thể có hai nơi. Hai chặng không chồng giờ. Lưu trên máy trước, có sẵn cột chung và xoá mềm; đồng bộ sau khi sửa doc và server ở repo `Agent`.
- **Hệ quả:** tới khi đồng bộ xong, agent chính không biết nơi ở, và gỡ app là mất dữ liệu nơi ở.

## 2026-12-30 — AI chỉ nêu điều kiện, app tự tính giờ họp
- **Bối cảnh:** user muốn AI hỏi thêm rồi gợi ý vài giờ họp. AI tự nghĩ ra giờ dễ đụng lịch hoặc sai nơi ở.
- **Quyết định (user duyệt hướng này):** AI hỏi phần còn thiếu rồi gửi `find_slots_json`; `SlotFinder` tính giờ từ Room. Thẻ chỉ cho thêm một giờ và kiểm tra lại lịch lúc bấm.
- **Ngày không ghi năm:** lấy năm để ngày nằm từ 60 ngày trước hôm nay trở đi (`util/AiDateParser.kt`), nên "3/1" gõ ngày 30/12/2026 là 2027. Có ghi thứ thì lấy năm khớp với thứ.

## 2026-12-30 — Đồng bộ nơi ở; thời tiết không bao giờ tự dựng số
- **Bối cảnh:** agent lịch đã nhận bảng `stays`; user giao làm theo `D:\py\git\Agent\docs\handover-to-my-schedule-weather-and-stays.md`. App từng tự dựng 7 ngày dự báo khi lỗi mạng, widget tự hiện "32°C, nắng".
- **Quyết định:** `stays` đồng bộ như bốn bảng kia (thay phần "chỉ lưu trên máy" ở quyết định nơi ở phía trên), nhưng không đặt lại chuông. Lưu số liệu thời tiết theo giờ, tính buổi lúc hiện, cùng công thức với `agent-core/agent_core/weather.py`. Lỗi thì giữ bản cũ kèm giờ cập nhật; migration v10 xoá dự báo cũ vì không phân biệt được thật hay bịa.
- **Chưa làm:** dự báo theo nơi ở (chờ user chọn).

## 2027-01-01 — AI trong app báo sai nơi; chỉ gửi nơi ở cho AI khi cần
- **Bối cảnh:** user chốt 2026-12-30 hai việc này, giao làm 2027-01-01. Agent chính đã có cảnh báo tương tự (D-42).
- **Quyết định:** AI chỉ nêu nơi và kiểu gặp của việc, app tự so với `stays` và hiện cảnh báo trên thẻ; cảnh báo trên thẻ không gửi cho AI. Ngoại lệ: không tìm được giờ họp ở X thì câu "đều lúc bạn không ở X" nằm trong chữ của chat nên AI đọc được ở lượt sau (cần để gợi ý đổi ngày). Nơi ở chỉ gửi khi các tin gần đây có từ về gặp gỡ, nơi chốn hoặc tên nơi đã ghi (trừ nơi tên "Nhà", vì chữ này quá thường gặp).
- **Vì sao dùng luật từ khoá:** để AI tự xin thì tốn thêm một lượt gọi mỗi lần. Sót từ khoá thì cảnh báo và gợi ý giờ họp vẫn đúng vì app tự tính.
- **Khác D-42:** chưa ghi nơi ở nào thì không báo gì; không có trường địa điểm riêng nên hai câu về địa điểm gộp làm một.

## 2027-01-01 — Chuông nhắc là tuỳ chọn, mặc định tắt (thay phần `has_reminder` của D-24)
- **Bối cảnh:** chuông bật sẵn ở mọi chỗ thêm lịch, nên đi làm, đi học, đánh cầu... đều kêu.
- **Quyết định (user):** thêm sự kiện thì không nhắc; người dùng tự bật ở việc cần nhắc. Áp cho thêm tay, AI và sự kiện agent gửi về.
- **Chi tiết (agent chọn):** vẫn tự bật khi người dùng nhờ AI nhắc, khi sự kiện được đánh dấu quan trọng, hoặc khi server có mốc nhắc trong `reminders`. Lịch cũ giữ nguyên chuông đang bật. AI dời lịch thì app mang chuông của lịch cũ sang. Xoá mốc nhắc cuối cùng ở một máy thì máy khác cũng tắt chuông (trước đây chấp nhận lệch, nhưng lần sửa sau ở máy kia lại bật chuông lại cho cả hai).
- **Lệch doc chuẩn (repo `Agent` đã sửa cùng ngày, D-44):** doc 13 mục 3.1 và 7, doc 14 mục 4.2 bước 3 và mục 10 ca 3, doc 12 (`create_event`, câu "app tự bật chuông mặc định 15 phút"), D-24. Công cụ MCP chưa có cách đặt mốc nhắc, và `agent-core` hiện không gửi `is_important`, nên mọi sự kiện agent chính thêm đều không kêu, kể cả khi user nhờ "nhắc mình". Cần thêm trường mốc nhắc vào `create_event`.

## 2027-01-01 — App đang mở thì tự đồng bộ 15 giây một lần
- **Bối cảnh:** user muốn thêm, sửa, xoá ở đâu cũng tự đồng bộ, không phải bấm nút. Chiều gửi lên đã tự động; chiều kéo về chỉ chạy khi mở app và 15 phút một lần.
- **Quyết định:** thêm `LiveSync` chạy khi app đang hiện; sau khi ghi chờ 2 giây thay vì 5. Màn sửa chụp sự kiện một lần lúc mở và chỉ ghi ô đã sửa, vì đồng bộ dày hơn dễ đè lên nội dung đang sửa. Không cần sửa server (khoảng 20 yêu cầu/phút mỗi máy, giới hạn 120).
- **App đóng (user đồng ý 15 phút, 2027-01-01):** WorkManager bị Android dồn lại khi máy nằm yên lâu, nên thêm báo thức `SyncAlarmReceiver` 15 phút một lần. Tài liệu Android nói báo thức loại này vẫn chạy trong Doze (không quá khoảng 9-15 phút một lần), nhưng không nói rõ có mạng; cần pin "Không hạn chế" và phải thử trên máy thật.
- **Giới hạn:** app đóng thì vẫn khoảng 15 phút. Nhanh hơn cần FCM (Redmi ROM nội địa không có) hoặc một dịch vụ nền luôn kết nối, có thông báo thường trực và tốn pin; user chọn giữ 15 phút.

## 2027-01-01 — Dự báo tự cập nhật khi app đóng; AI trong chat biết thời tiết
- **Bối cảnh:** dự báo chỉ được lấy khi mở app nên widget dễ cũ; chat AI không biết gì về thời tiết. User giao làm.
- **Quyết định (agent chọn cách làm):** lấy ở nền khoảng 1 giờ một lần, nhờ nhịp của `SyncWorker`, theo vị trí lần mở app gần nhất, không xin quyền vị trí ở nền. Chat gửi kèm đúng dự báo đang hiện trên lịch, chỉ khi người dùng hỏi tới thời tiết (theo từ khoá, như nơi ở), không gửi toạ độ.
- **Giới hạn:** đi sang nơi khác mà không mở app thì widget vẫn là dự báo nơi cũ. Chat chưa trả lời được nơi khác và tin bão (agent chính có).

## 2027-01-02 — Ghi chú trong app (D-45)
- **Bối cảnh:** user chốt thiết kế `docs/agent-chinh/notes-design-web-and-app.md`, giao app làm mục 5.
- **Khác doc, agent chọn:** (1) ghi chú chỉ chạy sau khi lịch đã đẩy **và** kéo xong; chỉ thêm vào cuối danh sách thì lỗi ghi chú vẫn chặn phần kéo lịch. (2) `unanswered` không bị xoá khi server trả `rejected`: một lần gửi trước có thể đã được lưu. (3) Trùng `updated_at` mà khác chữ thì không coi là bản của mình.
- **Mã bản trùng** tính từ mã và mốc của bản bị tách (`NoteRules.copyId`), nên màn viết đang mở tự tìm ra bản trùng mà đồng bộ vừa tạo.
- **Luật xung đột mới, user đồng ý 2027-01-02, chung với web** (thay bảng 3.3; đầy đủ ở `plans/reports/notes-conflict-rules-270102-1750-for-agent-repo.md`): nhớ dấu chữ và ghim của bản gốc để chỉ tách bản trùng khi cả hai bên cùng đổi chữ; gõ rồi xoá mà nơi khác vừa sửa thì chữ vừa gõ nằm trong Thùng rác; server cũ hơn bản gốc (khôi phục sao lưu) thì giữ bản ở máy. Repo `Agent` đã đưa vào doc ghi chú mục 3.3 (bản 2) cùng ngày; từ đó doc là chuẩn.

## 2027-01-02 — Nút AI trong ghi chú của app
- **Đổi D-45 mục 9 dòng 5** ("bản đầu AI không đọc ghi chú"), do user yêu cầu, chỉ cho nút này: AI đọc đúng ghi chú đang mở, khi người dùng bấm. Chat AI và agent chính vẫn không đọc ghi chú.
- User chọn một nút duy nhất, AI sửa thẳng trong ô, không menu, không xem trước. Để không mất chữ: có nút đổi lại bản trước khi còn ở màn viết; AI viết chưa hết, lỗi, hoặc ghi chú đã đổi trong lúc chờ thì giữ nguyên chữ.
- Gọi bên AI đang chọn trước, lỗi thì thử bên còn lại nếu có key (như chat).
