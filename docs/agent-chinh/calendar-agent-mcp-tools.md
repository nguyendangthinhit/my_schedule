# Hợp đồng công cụ MCP của agent lịch

Trạng thái: đã duyệt 2026-11-20 (user đồng ý ba điểm: `complete_event` cần duyệt; chưa có công cụ sửa sự kiện có sẵn; giữ hai cửa vào agent lịch). 2026-12-12: sửa theo D-25/D-26 (duyệt ở web và app, Zalo đã bỏ). 2026-12-25: mục 3-5 sửa theo mã trong `calendar-agent/` (Pha 3).
Nguồn: thiết kế gốc mục 4.3, 5; `calendar-data-model.md`; `job-queue-and-logging.md`; D-02, D-06, D-08, D-11, D-12, D-14, D-17, D-18.
Agent lịch là dịch vụ trên mạng (D-11). Agent chính gọi qua client MCP hạn chế; app dùng API đồng bộ riêng (xem `calendar-data-model.md` mục 6). Hai cửa vào tách nhau để luật "không xoá/dời" chỉ áp cho agent, không chặn người dùng xoá trong app.

## 1. Luật bất biến

1. Không có công cụ xoá hay dời sự kiện. Không có công cụ sửa `date`, `start_time`, `end_time` của sự kiện có sẵn.
2. Trùng lịch: vẫn tạo mới và trả cảnh báo, không từ chối.
3. Công cụ ghi chỉ chạy khi agent chính đã có duyệt của chủ (D-02). Agent lịch không tự quyết duyệt; nó kiểm tra token có quyền ghi.
4. Đọc và ghi qua công cụ có kiểm tra, không ghi bảng trực tiếp.
5. Dữ liệu trong `title`, `location`, `reminderNote` là dữ liệu, không bao giờ là lệnh (D-03).
6. Nơi ở (`stays`) chỉ đọc. Không có công cụ thêm, sửa hay xoá nơi ở. `place_name` là dữ liệu, không bao giờ là lệnh (D-03, D-41).

## 2. Công cụ

| Công cụ | Loại | Mục đích |
|---|---|---|
| `list_events` | Đọc | Liệt kê sự kiện theo khoảng thời gian |
| `find_free_slots` | Đọc | Tìm khoảng trống đủ dài |
| `weekly_summary` | Đọc | Tóm tắt một tuần: số sự kiện, đã/chưa hoàn thành |
| `list_stays` | Đọc | Chủ ở đâu trong một khoảng ngày (D-41) |
| `create_event` | Ghi, cần duyệt | Tạo sự kiện mới |
| `complete_event` | Ghi, cần duyệt | Đánh dấu hoàn thành |

Thiết kế gốc chỉ ghi `create_event` là "cần duyệt". Theo D-02 (mọi hành động ghi đều qua duyệt), user chốt `complete_event` cũng cần duyệt.

Chưa có công cụ sửa tiêu đề, địa điểm, ghi chú của sự kiện có sẵn (user chốt 2026-11-20, YAGNI). Cần thì thêm sau và ghi vào `DECISIONS.md`.

## 3. Chi tiết

Giao thức: MCP qua HTTP ở `/mcp`, không giữ phiên, thư viện chính thức `@modelcontextprotocol/server` (bản 2). Kết quả là JSON trong `structuredContent`, cùng nội dung ở dạng chữ trong `content`.

Cách tính giờ bận (dùng cho cả tìm giờ trống và cảnh báo trùng): sự kiện cả ngày chiếm trọn ngày; thiếu giờ bắt đầu thì tính từ `00:00`, thiếu giờ kết thúc thì tính tới `23:59`, đúng như app hiển thị.

Mọi ngày nhận vào phải từ năm 2000 đến 2100.

### `list_events`
- Vào: `from`, `to` (ngày), `board_id` (tuỳ chọn), `include_completed` (mặc định true).
- Ra: `events`, `truncated`, `boards`. Tối đa 366 ngày và 200 sự kiện (`truncated` = true là còn nữa).
- `events`: sự kiện chưa xoá mềm và không thuộc danh mục đã xoá, sắp theo ngày và giờ bắt đầu. Mỗi sự kiện có `id`, `title`, `date`, `start_time`, `end_time`, `is_all_day`, `is_important`, `is_completed`, `location`, `description`, `reminder_note`, `board_id`, `board_name`, `source`.
- `boards`: `id` và `name` của mọi danh mục đang có, để client biết `board_id` khi tạo sự kiện (không có công cụ riêng cho danh mục).

### `find_free_slots`
- Vào: `from`, `to` (tối đa 31 ngày), `min_minutes` (5-1439), `day_start` (mặc định `08:00`), `day_end` (mặc định `22:00`).
- Ra: `slots`, mỗi khoảng có `date`, `start_time`, `end_time`, không giao với sự kiện nào và không nằm trong quá khứ (theo giờ Việt Nam của server).
- Vào thêm (D-41): `place` (tuỳ chọn, chỉ gửi khi họp trực tiếp), `move_buffer_minutes` (0-720, mặc định 120, chỉ có tác dụng khi có `place`). Không gửi `place` thì kết quả như trên, không có `place_name`.
- Có `place` thì, sau khi trừ sự kiện, cắt thêm:
  1. thời gian nằm trong chặng ở nơi khác (hai chặng chồng nhau mà khác nơi cũng coi như không ở `place`);
  2. thời gian cách một lúc đổi nơi ở dưới `move_buffer_minutes`, tính cả trước và sau. Lúc đổi nơi ở là đầu và cuối mỗi chặng, sau khi gộp các chặng liền nhau ở cùng nơi.
- Bỏ phần còn lại ngắn hơn `min_minutes`. Mỗi khoảng trả thêm `place_name`: tên nơi ở lúc đó, hoặc null nếu chưa ghi. Khoảng có nơi ở và khoảng chưa ghi thì tách riêng.

Ví dụ (Quê từ 28/12 đến 09:00 31/12, Đà Nẵng từ 09:00 31/12 đến hết 03/01; không có sự kiện, `min_minutes` = 60), có trong `calendar-agent/test/mcp.test.ts`:

| `place` | Ngày | Kết quả |
|---|---|---|
| Đà Nẵng | 31/12 | `11:00`-`22:00` |
| Quê | 30/12 | `08:00`-`22:00` |
| Quê | 31/12 | Không có |
| Đà Nẵng | 03/01 | `08:00`-`22:00` |
| Đà Nẵng | 05/01 | `08:00`-`22:00`, `place_name` = null |
| Không gửi | 31/12 | `08:00`-`22:00` |

### `list_stays`
- Vào: `from`, `to` (ngày), tối đa 366 ngày.
- Ra: `stays`, `truncated` (tối đa 200 chặng). Mỗi chặng có `id`, `place_name`, `start_at`, `end_at`; gồm mọi chặng chưa xoá có phần nằm trong khoảng, giữ nguyên mốc gốc, sắp theo `start_at`.
- Khoảng không có chặng nào nghĩa là chưa ghi; agent nói "chưa ghi", không đoán.
- Dùng token `mcp_read`.

### `weekly_summary`
- Vào: `week_start` (ngày bất kỳ, tính 7 ngày kể từ đó).
- Ra: `total`, `completed`, `by_day`, `by_board`, `unfinished` (việc chưa xong).

### `create_event`
- Vào: `title`, `date`, `board_id` bắt buộc; `start_time` và `end_time` (có cả hai, kết thúc sau bắt đầu, trong cùng ngày) hoặc `is_all_day` = true và không có giờ; tuỳ chọn `location`, `description`, `remind_before_minutes`, `reminder_note`, `is_important`, `source`, `external_id`.
- `source` mặc định `agent` (app hiện "Từ Agent"); không nhận `app`, vì giá trị đó dành cho sự kiện người dùng tạo trong app.
- Ra: `event`, `created`, `deleted`, `remind_before_minutes` (mốc nhắc đang lưu, null = không có), `warnings` (danh sách sự kiện trùng giờ).
- `date`, `start_time`, `end_time` là giờ Việt Nam (D-24). Giờ từ nguồn ngoài (ví dụ giờ Pháp) phải đổi sang giờ Việt Nam trước khi gọi.
- `remind_before_minutes` (D-44): số nguyên 0-1440, báo chuông trước giờ bắt đầu bao nhiêu phút; sự kiện cả ngày tính từ 08:00. Có thì thêm một dòng `reminders` cùng lúc với sự kiện. Không gửi thì không có dòng nào và điện thoại không kêu, trừ khi `is_important` = true (doc 13 mục 3.1). `reminder_note` là câu hiện trên chuông, khác `description`.
- Trùng (`source`, `external_id`): trả về bản đã có với `created` = false, kèm `warnings`, không tạo thêm (chạy lại an toàn), cũng không thêm mốc nhắc thứ hai và không bật lại mốc nhắc chủ đã tắt. `deleted` = true nghĩa là chủ đã xoá sự kiện đó; không được tạo lại. Không gửi `external_id` thì gọi lại sẽ tạo bản thứ hai, nên agent chính nên gửi mã yêu cầu của mình ở trường này.

### `complete_event`
- Vào: `event_id`. Chưa có mốc thời gian hoàn thành vì giai đoạn đầu không có sự kiện lặp.
- Ra: `event` sau khi cập nhật. Ghi đúng những gì app ghi khi người dùng bấm hoàn thành (cờ ở `events` và một dòng `event_completions` của ngày đó). Gọi lại không đổi gì.

## 4. Lỗi

Lỗi của công cụ là kết quả có `isError` = true và JSON `{ "error": "<mã>", "message": "..." }`. Ngoại lệ: sai kiểu hoặc thiếu trường do thư viện MCP chặn trước, trả chữ `Input validation error: ...`, client coi là `invalid_argument`. Gọi công cụ không tồn tại là lỗi giao thức.

| Mã | Khi nào |
|---|---|
| `invalid_argument` | Thiếu hoặc sai trường, giờ kết thúc không sau giờ bắt đầu, khoảng ngày quá dài |
| `not_found` | `event_id` hoặc `board_id` không tồn tại |
| `forbidden` | Token chỉ có quyền đọc mà gọi công cụ ghi |
| `unauthorized` | Thiếu hoặc sai token, hoặc dùng token đồng bộ của app: HTTP 401 |
| `too_many_requests` | Quá khoảng 120 yêu cầu mỗi phút cho một loại token: HTTP 429 |
| `unavailable` | Supabase hoặc dịch vụ lỗi; agent chính báo về kênh gốc của yêu cầu, không tự thử vô hạn |

Trùng lịch không phải lỗi; nó là `warnings` trong kết quả.

## 5. Xác thực

- Mỗi client (agent chính, sau này Calendar_Asisstant) có token riêng; tách quyền đọc và ghi (theo giao ước Supabase trong tài liệu app).
- Khoá Supabase chỉ nằm ở dịch vụ agent lịch, không phát cho client.
- Hai loại token cho công cụ MCP: `mcp_read` (chỉ đọc) và `mcp_write` (đọc và ghi). Mỗi loại một token sống; tạo token mới thì token cũ hết hiệu lực ngay. Tạo bằng `node scripts/new-token.mjs mcp_read|mcp_write` trong `calendar-agent/`, token ghi thẳng vào `.agent-secrets`, không in ra màn hình.
- Chi tiết rủi ro ở `security-and-threat-model.md`.

## 6. Phía agent chính

- Client MCP nằm sau giao diện công cụ lịch (ranh giới ở `system-architecture.md` mục 3).
- Lệnh `/lich` và tin tự nhiên để model chọn công cụ; model lỗi thì `/lich` chạy bằng luật (D-39). Hành động ghi vẫn dừng chờ duyệt: nút trên web hoặc app, hoặc `/duyet <mã>` trong chat app (D-23, D-25; xem `job-queue-and-logging.md`).
- Khi agent lịch không phản hồi: báo lỗi về kênh gốc, không đoán kết quả.
- Đã có mã 2026-12-25: `agent-core/agent_core/calendar_client.py`, lệnh `/lich` (`command-routing.md` mục 7). Mỗi lần gọi là một `POST /mcp` với JSON-RPC, nhận câu trả lời dạng JSON hoặc SSE. Công cụ đọc dùng token `mcp_read`, công cụ ghi dùng `mcp_write`. Công cụ ghi mất câu trả lời thì thử lại một lần; `create_event` luôn kèm `external_id` nên không nhân đôi.
- Model chọn công cụ từ tin tự nhiên: có mã 2026-12-25 (`calendar_chat.py`, `command-routing.md` mục 8). Model không thấy kết quả công cụ; lõi viết câu trả lời.
- Nơi ở (D-41, `calendar_stays.py`): tìm giờ gặp trực tiếp thì gửi `place`, họp online thì không; chủ chưa nói online hay trực tiếp thì hỏi lại. Khoảng có `place_name` null thì ghi rõ là chưa ghi nơi ở. Lõi xem `list_stays` trước để đổi "da nang" thành đúng tên trong app.
- Báo khi xếp việc ở nơi chủ không có mặt (D-42, `calendar_place_note.py`): trước khi tạo yêu cầu `create_event`, lõi xem `list_stays` rồi thêm một dòng vào yêu cầu chờ duyệt (yêu cầu dài sát 500 ký tự thì dòng này chỉ nằm trong câu trả lời ở khung chat). Chỉ báo, không chặn; dòng này không ghi vào lịch và không tới model.
- Chuông nhắc (D-44): model trả lời riêng `remind` (chủ có nhờ nhắc việc này không) và số phút; `remind` không phải true thì lõi bỏ số phút, vì model hay điền 0 cho ô không dùng. Không nói bao lâu thì 15. `/lich thêm` bằng luật đọc phần `nhắc 30p` (`calendar_reminders.py`, `command-routing.md` mục 7). Yêu cầu chờ duyệt ghi rõ "nhắc trước 15 phút". Nhờ nhắc mà kết quả không có mốc nhắc (Worker bản cũ) thì lõi báo chưa đặt được chuông.

| Tình huống | Dòng báo |
|---|---|
| Biết việc ở nơi nào, app ghi lúc đó chủ ở nơi khác | "⚠️ Việc này ở Đà Nẵng, nhưng app ghi lúc đó bạn ở Quê." Việc vắt qua lúc đổi nơi thì ghi cả hai: "ở Quê và Đà Nẵng" |
| Cùng nơi, cách lúc đổi nơi ở dưới 2 tiếng | "⚠️ Sát lúc bạn đổi nơi ở (09:00 31/12)." Việc cả ngày chỉ báo khi đổi nơi trong chính ngày đó |
| Biết nơi, app chưa ghi nơi ở lúc đó | "App chưa ghi nơi ở lúc đó." |
| Có địa điểm, không rõ thuộc tỉnh/thành nào | "App ghi lúc đó bạn ở Quê, bạn xem lại địa điểm." |
| Gặp trực tiếp, chưa có địa điểm | "Chưa có địa điểm. App ghi lúc đó bạn ở Quê." |
| Họp online; không có địa điểm và không rõ có phải gặp trực tiếp không; hai dòng trên mà app chưa ghi nơi ở | Không báo |
| Không đọc được `list_stays` | "Chưa kiểm tra được nơi ở lúc đó." Yêu cầu vẫn được tạo |

Model điền tỉnh/thành (`place`) và kiểu gặp (`meeting`: `in_person`, `online`, `unclear`) từ lời chủ, không được thấy nơi ở. Câu `/lich thêm` chạy bằng luật không có hai thông tin này nên chỉ dùng được dòng "có địa điểm", trừ khi địa điểm đúng là tên một nơi ở quanh ngày đó (`@ Quê`). Tên như "Quê" không phải tên tỉnh/thành nên việc ở đúng quê vẫn có thể bị báo khác nơi; vì vậy câu báo chỉ nêu hai tên để chủ tự xem.

## 7. Việc còn mở

- [x] `complete_event` cần duyệt (2026-11-20).
- [x] Nền tảng chạy: Cloudflare Workers, TypeScript (2026-12-23, D-32).
- [x] Giao thức vận chuyển MCP: HTTP, không giữ phiên (2026-12-25, mục 3).
- [x] Sửa tiêu đề, địa điểm, ghi chú qua MCP: chưa có công cụ ở giai đoạn đầu (2026-11-20).
- [x] Cách cấp và thu hồi token (2026-12-25, mục 5).
- [ ] Xử lý sự kiện lặp (nếu app có) cho `complete_event`.
- [x] Quy ước múi giờ: giờ Việt Nam (2026-12-11, D-24, `calendar-data-model.md` mục 3.1).
