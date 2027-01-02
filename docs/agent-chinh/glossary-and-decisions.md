# Thuật ngữ và sổ quyết định

Trạng thái: đã duyệt 2026-11-07; thêm D-14 đến D-19 ngày 2026-11-17; 2026-12-12: sửa theo D-25/D-26 (bỏ Zalo, thêm kênh app qua relay).
Nguồn: `vision-and-scope.md`, `system-architecture.md`, `.claude/mykit/instruction/DECISIONS.md`, `ISSUES.md`.
Doc này chỉ tra cứu: định nghĩa ngắn và danh sách quyết định đã chốt. Lý do chi tiết nằm ở doc nguồn; khi lệch nhau thì sửa doc này theo `DECISIONS.md`.

## 1. Thuật ngữ

### Thành phần

| Thuật ngữ | Nghĩa |
|---|---|
| Agent chính | Bộ điều phối chạy trên laptop: nhận tin từ web hoặc app, xác thực người gửi, định tuyến, xin duyệt, quản lý job, trả kết quả |
| Giao diện web | Trang web của agent chính ở `127.0.0.1`: chat, xem job và log, duyệt. Giao diện chính khi ngồi ở laptop |
| Kênh | Nơi chủ chat với agent chính: web (localhost) hoặc app Android qua relay (khi ra ngoài, D-25). Hai kênh làm được cùng việc nhưng hội thoại tách biệt (D-17) |
| Agent code | Lớp bọc `codex exec` (chỉ Codex, D-20), chạy trên repo trong danh sách cho phép; chỉ đọc mặc định, sửa trên nhánh git riêng |
| Agent lịch | Dịch vụ API/MCP chạy trên mạng, đứng trước DB lịch duy nhất; giữ luật "không xoá/dời" |
| Calendar_Asisstant | Dự án có sẵn, lấy lịch từ Gmail, Slack, Teams, Google Chat. Hoãn, chưa nối với agent lịch (tên giữ đúng chính tả của thư mục) |
| my_schedule | App lịch cá nhân Android. Room là bản sao cục bộ, đồng bộ hai chiều qua API của agent lịch |
| Supabase | Postgres làm DB lịch duy nhất; chỉ agent lịch truy cập |
| Za-go (đã bỏ, D-25) | Thư viện Go không chính thức để gửi nhận tin Zalo; không còn dùng |
| App agent | App Android (Kotlin) của agent, không liên quan `my_schedule`: chat, job, duyệt trên điện thoại (`agent-app/`, có mã từ 2026-12-12; D-25, D-26) |
| Relay | Worker Cloudflare + Durable Object: chuyển khung giữa app và lõi, không lưu tin (`relay-worker/`, chưa có mã; D-25, D-26) |
| Cổng Zalo (đã bỏ, D-25) | Tiến trình Go nhỏ từng giữ phiên Zalo; mã cũ ở `zalo_cu/`. Thay bằng relay và app ở trên |
| Lõi | Phần Python của agent chính: định tuyến, gọi model, duyệt, job, SQLite, backend web |
| 9router | Proxy model cục bộ (`localhost:20128/v1`), API tương thích OpenAI, dự phòng nhiều nhà cung cấp |

### Khái niệm vận hành

| Thuật ngữ | Nghĩa |
|---|---|
| Allowlist (đã bỏ, D-25) | Danh sách ID Zalo từng được nhận lệnh. Kênh app xác thực bằng token (D-26) |
| Định tuyến lai | Lệnh có tiền tố (`/code`, `/lich`, `/trangthai`, `/duyet`) đi thẳng bằng luật, không gọi model; tin tự nhiên mới gọi model chọn công cụ. Riêng `/lich` do model đọc, luật làm dự phòng (D-39) |
| Duyệt (`/duyet <mã>`) | Bước xác nhận trên web (nút duyệt) hoặc app (nút, hoặc `/duyet <mã>` trong chat app) trước mọi hành động ghi (sửa code, ghi lịch, đẩy git) |
| Job | Một lần chạy agent code: có mã riêng, lưu SQLite, chạy nền; tóm tắt ngắn về kênh đã gửi, bản đầy đủ lưu file log (xem được trên web) |
| Log job có cấu trúc | Bản ghi gồm mã job, dự án, task, thời điểm, kết quả, commit; là điểm nối cho phạm vi 2 |
| Chỉ đọc mặc định | Mọi công cụ khởi đầu ở quyền đọc; ghi cần duyệt |
| Kit doc-first | Bộ tài liệu đặt trong repo để agent code đọc trước khi sửa. Mô tả đầy đủ ở `doc-first-kit.md` (chưa viết) |
| Pha 0 / spike | Thử nhanh trước khi viết mã: 9router, `codex exec`, kênh app qua relay (Za-go đã bỏ, D-25) |
| Phạm vi 1 / 2 | 1: agent chính, agent code, agent lịch. 2: agent bộ nhớ dự án (NCKH lần 2), chỉ chừa chỗ nối |

### Lịch và dữ liệu

| Thuật ngữ | Nghĩa |
|---|---|
| MCP | Giao thức công cụ mà agent chính dùng để gọi agent lịch (`list_events`, `create_event`...) |
| Luật "không xoá/dời" | Agent lịch chỉ tạo mới và gắn cảnh báo trùng, không xoá hay dời sự kiện có sẵn |
| `source` | Cột của `events`: nguồn sự kiện (gmail, slack, app) |
| `external_id` | Cột của `events`: mã ở nguồn ngoài, để chạy lại không tạo trùng |
| `updatedAt` | Mốc thời gian dùng giải xung đột đồng bộ: lấy bản mới hơn |
| RLS | Row Level Security của Postgres. Hiện không dùng làm đường truy cập của app (xem D-08) |
| Nơi ở (`stays`) | Khoảng thời gian chủ ở một nơi, nhập trong my_schedule. Dùng để tô màu lịch và tránh xếp họp trực tiếp sai nơi |
| Ghi chú (`notes`) | Chữ chủ tự viết trên trang `/notes` hoặc trong my_schedule. AI không đọc ở bản đầu (D-45) |
| Bảng đồng bộ | `events`, `boards`, `reminders`, `event_completions`, `stays`, `notes`. `holidays` và `weather_forecasts` sinh lại được nên không đồng bộ |

## 2. Sổ quyết định

Chỉ thêm, không xoá. Mã D-xx dùng để các doc khác trích dẫn. Bản gốc theo thời gian ở `DECISIONS.md`.

| Mã | Ngày | Quyết định | Doc liên quan |
|---|---|---|---|
| D-01 | 03/11 | Định tuyến lai: lệnh tiền tố đi bằng luật, tin tự nhiên gọi model | `system-architecture.md` |
| D-02 | 03/11 | Mặc định chỉ đọc; ghi code, ghi lịch, đẩy git phải duyệt trên Zalo (nay web hoặc app, D-23, D-25) | `approval-and-permissions.md` (chưa viết) |
| D-03 | 03/11 | Chỉ nhận lệnh từ ID Zalo của chủ; nội dung tin, email, file repo chỉ là dữ liệu, không là lệnh. [D-25, D-26: Zalo đã bỏ; kênh app xác thực bằng token] | `security-and-threat-model.md` (chưa viết) |
| D-04 | 03/11 | Mọi lời gọi model của agent chính đi qua 9router | `model-gateway-9router.md` (chưa viết) |
| D-05 | 03/11 | Kênh và công cụ code nằm sau giao diện riêng để thay được | `system-architecture.md` mục 3 |
| D-06 | 04/11 | Một DB lịch duy nhất (Supabase) sau agent lịch API/MCP; agent chính không giữ lịch riêng | `system-architecture.md` |
| D-07 | 04/11 | Agent chính giữ SQLite cục bộ chỉ cho job và log | `job-queue-and-logging.md` (chưa viết) |
| D-08 | 04/11, chốt lại 07/11 | my_schedule và Calendar_Asisstant chỉ gặp nhau qua agent lịch. 07/11: my_schedule đồng bộ qua API của agent lịch, không nối thẳng Supabase (ISS-001); RLS/trigger phía DB để sau | `calendar-sync-my-schedule.md` (nháp) |
| D-09 | 04/11 | `events` thêm `source` và `external_id` | `calendar-data-model.md` (chưa viết) |
| D-10 | 05/11 | Bộ doc riêng 24 loại cho dự án agent thay bộ 11 loại; viết từng doc, doc cần nghĩ thì dừng và ghi câu hỏi mở; hoãn bước 2 đến 4 của setup bộ kit | `doc-map.md` |
| D-11 | 07/11 | Agent lịch chạy như dịch vụ trên mạng, không đặt trên máy cá nhân, để điện thoại đồng bộ khi máy tắt. Nền tảng: Cloudflare Workers (D-32, 23/12) | `deployment-and-operations.md` (chưa viết) |
| D-12 | 07/11 | Giai đoạn đầu chỉ làm 3 khối: agent lịch (mức đơn giản), agent code, agent chính. Calendar_Asisstant hoãn, chưa sửa, chưa nối (ISS-003) | `development-roadmap.md` |
| D-13 | 07/11 | Chốt thứ tự các pha lộ trình (Pha 0 spike, 1 agent chính, 2 agent code, 3 agent lịch, 4 ghép, 5 đánh giá); Pha 3 độc lập, được phép làm song song. Số tuần và cổng nghiệm thu chi tiết vẫn mở | `development-roadmap.md` |
| D-14 | 17/11 | Agent chính là bộ điều phối chạy local trên laptop, giao diện chính là web ở `127.0.0.1` (chat, job, duyệt). Zalo chỉ là kênh chat từ xa khi chủ ra ngoài (laptop vẫn bật), làm được cùng việc như chat trên web; Za-go chỉ là adapter. Thay mục "giao diện web riêng" trong danh sách ngoài phạm vi [D-25 (2026-12-12): phần Zalo đã bỏ; kênh từ xa là app qua relay] | `system-architecture.md`, `web-interface.md` (chưa viết) |
| D-15 | 17/11 | Job, trạng thái duyệt và log lưu SQLite cục bộ trên laptop (chốt điểm còn mở của D-07) | `job-queue-and-logging.md` |
| D-16 | 17/11 | Lõi agent chính (kèm backend web, lớp bọc agent code) viết bằng Python; cổng Zalo viết bằng Go vì Za-go là thư viện Go, chạy thành tiến trình riêng, nối với lõi qua HTTP localhost. Phần mới mặc định Python, chỉ dùng Go khi bắt buộc hoặc tốt hơn rõ rệt và ghi lý do. [D-25: cổng Go đã bỏ; lõi chỉ còn Python] | `system-architecture.md` mục 1 |
| D-17 | 17/11 | Hội thoại trên web và trên Zalo tách biệt, không chung ngữ cảnh hay lịch sử chat [D-25, D-26: Zalo đã bỏ; nay là app, kênh `app`] | `system-architecture.md` mục 4 |
| D-18 | 17/11 | Bảng job trên web hiện mọi job (kể cả job giao từ Zalo); yêu cầu duyệt chỉ trả lời được ở kênh đã tạo ra nó; hành động được làm không cần duyệt vẫn bị bọc harness để agent không tự làm mọi việc [D-25, D-26: Zalo đã bỏ; bảng job hiện ở web và app] | `system-architecture.md` mục 4, `approval-and-permissions.md` |
| D-23 | 11/12 | Thay một phần D-18: mọi yêu cầu duyệt được ở cả web (nút) và Zalo (`/duyet <mã>`), quyết định đầu thắng, kết quả báo về kênh gốc. Chấp nhận rủi ro T19. [D-25, D-26: Zalo đã bỏ; duyệt ở web và app] | `approval-and-permissions.md`, `security-and-threat-model.md` T19 |
| D-19 | 17/11 | Mã app my_schedule: bản chính ở ổ C (Android Studio), bản clone ở ổ D chỉ để đọc, `git pull` trước khi đọc; việc cần máy ảo ghi chú để trợ lý code bên dự án app làm; codebase agent và bộ kit sẽ push lên git để đồng bộ; `my_schedule/` nằm trong `.gitignore` của repo `Agent` (hai repo tách nhau, không submodule) | `DECISIONS.md` |
| D-20 | 24/11 | Agent code chỉ dùng Codex (`codex exec`) dưới máy; agent chính gọi xuống máy chỉ qua Codex, Codex làm phần còn lại. Bỏ CLI code khác khỏi phạm vi 1 | `DECISIONS.md` |
| D-24 | 11/12 | Lịch: `date`/`start_time`/`end_time` là giờ Việt Nam (agent chính đổi giờ nguồn ngoài trước khi ghi); giữ riêng `description` và `reminder_note`; `has_reminder` chỉ ở app, bật mặc định cho sự kiện mới kéo về [D-44: nay mặc định tắt]; `/sync/v1/status` trả `server_time` | `calendar-data-model.md` mục 3.1, `calendar-sync-my-schedule.md` mục 3.3 |
| D-25 | 12/12 | Bỏ kênh Zalo (code và doc cũ ở `zalo_cu/`). Kênh từ xa là app Android riêng của agent, nối qua relay Cloudflare (Worker + Durable Object, không lưu tin); lõi mở kết nối ra, không nhận vào. Thay phần Zalo của D-14, D-17, D-18, D-23 và phần Go của D-16. Web localhost vẫn là giao diện chính. Bảo mật server để sau theo chốt của user | `app-channel.md`, `system-architecture.md`, `development-roadmap.md` |
| D-26 | 12/12 | Thiết kế kênh app: hội thoại là kênh `app`, tách khỏi web (D-17); bảng job hiện mọi job; duyệt ở web và app (D-23); hai token cố định (`LAPTOP_TOKEN`, `APP_TOKEN`) trong secret Worker, app nhận token bằng QR trên web; relay không lưu, bên kia offline thì báo `peer_offline`; app bù tin bằng `history`, chống trùng theo (`app`, `id`) | `app-channel.md` |
| D-41 | 30/12 | Thêm bảng đồng bộ `stays` (nơi ở theo chặng). Chủ nhập và sửa trong my_schedule; agent chính chỉ đọc qua MCP, tên nơi không gửi cho model | `calendar-data-model.md` mục 3.4b, `calendar-agent-mcp-tools.md` |
| D-42 | 30/12 | Yêu cầu thêm lịch báo khi việc ở nơi chủ không có mặt hoặc sát lúc đổi nơi ở. Chỉ báo, không chặn. Thay phần "không cảnh báo" của D-41 | `calendar-agent-mcp-tools.md` mục 6 |
| D-43 | 01/01 | Tìm tin thời tiết trên web bằng công cụ của OpenAI qua 9router, không dùng Firecrawl. Chỉ thời tiết, không kèm link | `command-routing.md` mục 9 |
| D-44 | 01/01 | Chuông nhắc mặc định tắt, chỉ kêu khi chủ nhờ nhắc hoặc sự kiện quan trọng. `create_event` nhận `remind_before_minutes`; `/lich thêm` nhận `nhắc 30p`. Thay phần `has_reminder` của D-24 | `calendar-data-model.md` mục 3.1, `calendar-agent-mcp-tools.md` mục 3, `command-routing.md` mục 7 |
| D-45 | 02/01 | Ghi chú trên web và trong my_schedule, lưu ở Supabase, đi chung đường đồng bộ lịch. Hai nơi cùng sửa thì giữ cả hai bản. Bản đầu AI không đọc. Thay phần hoãn app ghi chú của D-30 | `notes-design-web-and-app.md` |

## 3. Quyết định đang chờ

Chưa chốt, đã có đề xuất hoặc đang chờ thông tin. Chi tiết vấn đề lâu dài ở `ISSUES.md`.

| Chủ đề | Đề xuất / tình trạng | Chờ |
|---|---|---|
| Chặn đọc file bí mật trong job | Đã có 2026-12-24: permission profile + sandbox MXC (D-33) | Doc 16, 17 |
| Ngôn ngữ agent lịch | Đã chốt 2026-12-23: TypeScript (D-32) | Doc 20 |
| Codex | Chốt 2026-11-25: tài khoản ChatGPT chủ đã đăng nhập sẵn | Kiểm khi code xong và chạy thử thật |
| Bảo mật relay (ngoài token) | Làm sau, theo chốt của user (D-25) | User |
| Model cho agent chính | Chọn sau khi mua API; cần hỗ trợ gọi công cụ | User |
| Tin gửi lúc agent tắt | Đã chốt D-26: relay không lưu, app báo offline | — |
| Nền tảng chạy agent lịch | Đã chốt 2026-12-23: Cloudflare Workers, Worker riêng (D-32) | Doc 20 |
| Số tuần và cổng nghiệm thu lộ trình | | Doc 4 |
| Calendar_Asisstant | Đổi đích ghi sang agent lịch, thêm `source`/`external_id` | Sau khi 3 khối đầu chạy (ISS-003) |
