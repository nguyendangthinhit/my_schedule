# Mô hình dữ liệu lịch

Trạng thái: đã duyệt 2026-11-20 (user đồng ý cả bốn đề xuất: cột giữ lại, tách hai cửa, hai cột chuông báo, UUID danh mục). Doc là chuẩn, code Room v5 sửa theo doc (mục 3.6). Còn mở: cảnh báo trùng, `user_id`. Phần "đề xuất" chưa được user chốt. Cập nhật 2026-12-11 (user chốt khi app làm Room v7 + đồng bộ): múi giờ giờ Việt Nam, giữ riêng `description` và `reminder_note`, `has_reminder` cục bộ (mục 3.1); mục 3.6 ghi tiến độ Room v7. Cập nhật 2027-01-01 (D-44): chuông mặc định tắt.
Nguồn: mã Room v5 và `my_schedule/docs/architecture.md` mục 2 (git pull 2026-11-20, commit 05d0ae1), `my_schedule/my-schedule-sync-app-tasks.md` (cột thêm cho đồng bộ), thiết kế gốc mục 5, D-06, D-08, D-09.
Mục 3.6 đã đối chiếu với entity Room v5 (đọc 2026-11-20). Bản `my_schedule/` ở ổ D chỉ để đọc (D-19); thay đổi chưa push ở ổ C thì chưa thấy.

## 1. Nguyên tắc

- Một nguồn sự thật: Supabase (Postgres), chỉ agent lịch truy cập (D-06, D-08).
- Room trên điện thoại là bản sao làm việc; widget, chuông báo, chế độ offline đọc từ Room.
- Sáu bảng đồng bộ: `events`, `boards`, `reminders`, `event_completions`, `stays` (thêm 2026-12-30, D-41), `notes` (ghi chú, 2027-01-02, D-45; cột và luật ở `notes-design-web-and-app.md`). `holidays` và `weather_forecasts` sinh lại được nên không đồng bộ.
- Xoá luôn là xoá mềm để thiết bị khác biết bản ghi đã bị xoá.

## 2. Cột chung cho bảng đồng bộ

| Cột | Có ở | Ý nghĩa |
|---|---|---|
| `id` | Room, Supabase | UUID sinh phía client (Room v5 đã dùng UUID). Hai nơi cùng tạo bản ghi không đụng khoá |
| `updated_at` | Room, Supabase | Epoch ms UTC, đặt lại mỗi lần ghi; dùng giải xung đột |
| `deleted_at` | Room, Supabase | Null nếu chưa xoá; có giá trị là xoá mềm |
| `server_updated_at` | Supabase | Do trigger đặt bằng `clock_timestamp()` mỗi lần insert/update (doc 14 mục 5); làm con trỏ kéo về, không dùng đồng hồ điện thoại |
| `dirty` | Chỉ Room | True nếu có thay đổi chưa đẩy lên; không có trên server |
| `user_id` | Chưa có | Giai đoạn đầu không tạo cột này (một người dùng, D-08 hoãn RLS); thêm bằng migration khi cần |

Doc chọn `deleted_at` (mốc thời gian, null nếu chưa xoá), không dùng cờ `isDeleted`. Room v5 cũng dùng `deleted_at`.

## 3. Bảng (thiết kế đích)

Doc này là chuẩn; code app viết lại theo doc (user chốt 2026-11-20). Tên cột là snake_case. Khác biệt với Room v5 hiện tại ở mục 3.6.

### 3.1 `events`

| Cột | Nguồn | Ghi chú |
|---|---|---|
| `id`, `title`, `date`, `start_time`, `end_time`, `location`, `reminder_note`, `board_id`, `is_completed` | Thiết kế đích | `date` dạng `yyyy-MM-dd`; giờ dạng `HH:mm` |
| `description` (text, null), `is_all_day` (bool), `is_important` (bool, mặc định false), `created_at` (epoch ms) | Giữ từ app (user chốt 2026-11-20) | `is_important`: thông báo toàn màn hình. `description` là mô tả sự kiện; `reminder_note` là câu hiện trên chuông. Hai cột riêng, không gộp (user chốt 2026-12-11) |
| `source` | Thêm (D-09) | Nguồn: `app`, `agent` (agent tạo theo lời chủ), `gmail`, `slack`... Tách sự kiện tự động khỏi nhập tay |
| `external_id` | Thêm (D-09) | Mã ở nguồn ngoài; cặp (`source`, `external_id`) unique để chạy lại không tạo trùng |
| Cột chung | Mục 2 | |

Giai đoạn đầu chưa có sự kiện lặp: không có `repeat_rule`, `repeat_days`, `repeat_end_date`; cũng chưa có `completed_at` và `has_reminder` ở `events` (nhắc nhở nằm ở bảng `reminders`). Thêm sau khi cần và ghi `DECISIONS.md`.

`has_reminder` chỉ có trong app, không đồng bộ. Mặc định tắt (D-44, user chốt 2027-01-01, thay cách bật sẵn 15 phút của D-24): sự kiện kéo về chỉ kêu khi có dòng chưa xoá trong `reminders` hoặc `is_important` = true. Agent đặt mốc nhắc bằng `remind_before_minutes` của `create_event` (doc 12). Xoá mốc nhắc cuối cùng ở một máy thì máy khác cũng tắt chuông, trừ sự kiện quan trọng.

Múi giờ (user chốt 2026-12-11, D-24): mọi `date`, `start_time`, `end_time` là giờ Việt Nam (Asia/Ho_Chi_Minh), lưu dạng chữ không kèm múi giờ. Agent chính đổi giờ của nguồn ngoài (ví dụ giờ Pháp trong email) sang giờ Việt Nam trước khi ghi. App giữ nguyên cách lưu. Các mốc epoch ms (`updated_at`, `created_at`, `completed_at`, `deleted_at`) vẫn là UTC.

### 3.2 `boards`

Cột: `id`, `name`, `color_hex`, `is_visible`, `sort_order`, cộng cột chung.

Có 10 danh mục mặc định: Công việc, Học tập, Đi chơi, Cuộc họp, Ngày lễ, Cá nhân, Sức khỏe, Tài chính, Việc cần làm, Gia đình. Mỗi danh mục phải có UUID cố định để mọi thiết bị ra cùng id; nếu không, cài lại app sẽ nhân đôi danh mục trên server. App hiện đã có bộ UUID cố định (`DefaultBoards.kt`, `00000000-0000-4000-a000-0000000000NN`); đích giữ nguyên bộ này (user chốt 2026-11-20); Supabase dùng đúng các UUID đó.

### 3.3 `reminders`

Mốc nhắc trước sự kiện: `id`, `event_id` (khoá ngoại), `remind_before_minutes`, cộng cột chung. Sự kiện cả ngày tính từ 08:00. Hai cột `is_triggered`, `notification_id` là trạng thái chuông báo riêng từng thiết bị: không đưa vào đích, không đồng bộ, chỉ giữ cục bộ trong app (user chốt 2026-11-20).

### 3.4 `event_completions`

Lịch sử hoàn thành: `id`, `event_id` (khoá ngoại), `occurrence_date` (`yyyy-MM-dd`, ngày hoàn thành), `completed_at` (epoch ms), cộng cột chung. Mốc là ngày vì giai đoạn đầu chưa có sự kiện lặp (user chốt 2026-11-20).

### 3.4b `stays`

Nơi chủ ở, theo từng chặng (D-41). Bảng độc lập, không có khoá ngoại. Dùng bảng riêng vì ngày không có sự kiện vẫn cần nơi ở và một ngày có thể có hai nơi.

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `id` | UUID | Sinh ở app |
| `place_name` | text, có ít nhất một ký tự khác khoảng trắng | Tên do chủ đặt: "Quê", "Đà Nẵng" |
| `start_at`, `end_at` | text `yyyy-MM-ddTHH:mm` | Giờ Việt Nam (D-24), không kèm múi giờ, không có giây. `end_at` không tính vào chặng: "hết 3/1" là `2027-01-04T00:00` |
| `color_hex` | text `#RRGGBB` | Màu trên lịch |
| `created_at` | epoch ms | |
| Cột chung | Mục 2 | |

- `end_at` phải sau `start_at`.
- Hai tên giống nhau khi bỏ khoảng trắng hai đầu và không phân biệt hoa thường là cùng một nơi. Cùng nơi thì cùng màu: đổi màu một chặng, app cập nhật mọi chặng cùng nơi.
- App không cho lưu hai chặng chồng giờ. Server **không** chặn (lý do ở doc 14 mục 5), nên bên đọc phải chịu được hai chặng chồng nhau.
- Khoảng không có chặng nào nghĩa là "chưa ghi", không phải "ở nhà".

### 3.5 Không đồng bộ

`holidays`, `weather_forecasts`: cache cục bộ trên điện thoại.

### 3.6 Khác biệt: Room v5 hiện tại so với đích (việc cho lần viết lại code)

Nguồn: entity Room v5 trong `my_schedule/` (đọc 2026-11-20). Code sai doc thì sửa code, không sửa doc.

| Hạng mục | Đích (doc này) | Room v5 hiện tại | Việc |
|---|---|---|---|
| Ngày sự kiện | `date` | `start_date` | Đổi tên |
| Địa điểm | `location` | Không có cột | Thêm cột |
| Ghi chú nhắc | `reminder_note` | Không có cột (có `description`, và bảng `reminders`) | Thêm cột; giữ riêng `description` (chốt 2026-12-11) |
| `source`, `external_id` | Có | Không có | Thêm cột |
| `user_id`, `server_updated_at` | Chỉ ở Supabase (mục 2) | Không có | Không thêm vào Room (server đặt) |
| `boards` | snake_case | camelCase (`colorHex`...) | Đổi tên |
| Xoá mềm, UUID, `updated_at`, `dirty` | Có | Đã có | Không |
| Cột app có, giữ trong đích | Có | `description`, `is_all_day`, `is_important`, `created_at` | Không |
| Cột app có, hoãn khỏi đích | Không (giai đoạn đầu) | `repeat_rule`, `repeat_days`, `repeat_end_date`, `completed_at`, `has_reminder` ở `events`; `is_triggered`, `notification_id` ở `reminders` | Giữ cục bộ hoặc bỏ khi viết lại |

Tiến độ (đọc `my_schedule` commit `de7294d`, 2026-12-11): Room v6 thêm `location`, `reminder_note`, `source`, `external_id` + unique (`source`, `external_id`); Room v7 đổi `start_date` thành `date`, cột `boards` sang snake_case, thêm bảng cục bộ `sync_rejections`. Bảng trên giữ làm lịch sử; các việc "đổi tên", "thêm cột" đã xong.

## 4. Quan hệ

```
boards 1 ── n events 1 ── n reminders
                    └──── n event_completions
stays, notes (đứng riêng)
```

Thứ tự đồng bộ: `boards` → `events` → `reminders` → `event_completions` → `stays` → `notes` (cha trước, con sau; `stays` và `notes` không có cha, đặt cuối để lỗi của chúng không chặn sự kiện).

## 5. Quy tắc dữ liệu

| Quy tắc | Chi tiết |
|---|---|
| Xung đột | Bản có `updated_at` mới hơn thắng; ghi log xung đột. Riêng `notes` giữ cả hai bản (`notes-design-web-and-app.md` mục 3) |
| Đẩy lên | Chạy lại nhiều lần vẫn an toàn (khoá là UUID, upsert) |
| Kéo về | Lấy dòng có `server_updated_at` lớn hơn con trỏ của bảng, sắp tăng dần, phân trang |
| Truy vấn đọc | Mặc định lọc `deleted_at IS NULL` |
| Trùng lịch | Tạo mới và gắn cảnh báo, không từ chối, không xoá/dời bản có sẵn |
| Chống tạo trùng từ nguồn ngoài | Unique (`source`, `external_id`) |

Cách thể hiện "cảnh báo trùng" trong dữ liệu (cột riêng hay tính khi truy vấn): tính khi tạo sự kiện, không thêm cột (2026-12-25).

## 6. Hai cửa vào agent lịch

Luật "không xoá/dời" của agent lịch áp cho công cụ MCP mà các agent gọi. Người dùng vẫn phải sửa, dời, xoá sự kiện của chính mình trong app. Vì vậy tách hai cửa (user xác nhận 2026-11-20):

| Cửa | Ai dùng | Quyền |
|---|---|---|
| API đồng bộ | my_schedule | Đẩy/kéo đầy đủ, gồm sửa và xoá mềm do người dùng thực hiện, cả `stays` và `notes`. Trang `/notes` của agent chính cũng đi cửa này bằng token loại `notes`, chỉ chạm được bảng `notes` |
| Công cụ MCP | Agent chính (và sau này Calendar_Asisstant) | Không có công cụ xoá hay dời; `stays` chỉ đọc; `notes` không đọc được; chi tiết ở `calendar-agent-mcp-tools.md` |

Nếu không tách, luật "không xoá/dời" sẽ mâu thuẫn với việc người dùng xoá sự kiện trong app.

## 7. Việc còn mở

- [x] Đọc mã Room, lập bảng khác biệt (mục 3.6) (2026-11-20).
- [x] `deleted_at` (mốc thời gian), theo mã Room (2026-11-20).
- [x] Cột giữ/hoãn khỏi đích: giữ `description`, `is_all_day`, `is_important`, `created_at`; hoãn sự kiện lặp và các cột liên quan (2026-11-20).
- [x] `is_triggered`, `notification_id`: không đưa vào đích (2026-11-20).
- [x] Giữ bộ UUID cố định của 10 danh mục (2026-11-20).
- [x] Doc 12 đã có `description`, `is_all_day`, `is_important` trong `create_event`/`list_events` (2026-12-25).
- [x] Quy ước múi giờ: giờ Việt Nam (2026-12-11, mục 3.1).
- [x] `description` và `reminder_note` giữ riêng; `has_reminder` cục bộ (2026-12-11), mặc định tắt, bật khi có `reminders` hoặc `is_important` (2027-01-01, D-44).
- [x] Cảnh báo trùng: tính khi gọi `create_event`, không thêm cột (2026-12-25).
- [x] Tách hai cửa (mục 6) (2026-11-20).
- [x] `user_id`: thêm khi cần RLS (2026-12-24, làm theo đề xuất trong plan agent lịch).
- [ ] Sao lưu `schedule_database` và việc bỏ `fallbackToDestructiveMigration` (thuộc `calendar-sync-my-schedule.md`). Migration v3→v4→v5 đã có trong app.
