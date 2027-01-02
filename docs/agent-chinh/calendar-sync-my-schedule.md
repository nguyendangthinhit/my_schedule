# Đồng bộ my_schedule ↔ Supabase (API đồng bộ của agent lịch)

Trạng thái: đã duyệt 2026-11-23. Chữ "đề xuất" trong doc nay là đã chốt, gồm: seed 10 danh mục ở Supabase và `updated_at = 0` ở app (mục 6), chấp nhận chậm tối đa 15 phút (mục 4.4), ngưỡng cảnh báo lệch đồng hồ 2 phút (mục 7). Chốt 2026-11-21: cấp token bằng QR in ra terminal (mục 8.1). Chốt 2026-12-11 (khi app viết mã đồng bộ): `/status` trả trường `server_time` (mục 3.3), dấu `rejected` là bảng `sync_rejections` (mục 4.1), giờ Việt Nam và `has_reminder` (doc 13 mục 3.1).
Nguồn: `calendar-data-model.md` (mục 2, 5, 6), `calendar-agent-mcp-tools.md`, `system-architecture.md` mục 4 luồng 5, `security-and-threat-model.md` T7, T8, T10; `my_schedule/my-schedule-sync-app-tasks.md` (bước 5 đến 10); mã Room v5 (`EventRepository.kt`, `ScheduleDao.kt`, `SampleDataSeeder.kt`, `AppDatabase.kt`; git pull 2026-11-21, commit 9e571ea); D-06, D-08, D-09, D-11.
Doc này là cửa thứ nhất trong hai cửa vào agent lịch (`calendar-data-model.md` mục 6). Cửa MCP cho agent ở doc 12.

## 1. Phạm vi và nguyên tắc

- App chỉ nói chuyện với agent lịch qua HTTPS. App không giữ khoá Supabase, không dùng `supabase-kt`, không có đăng nhập Supabase (D-08).
- App chủ động kết nối ra; điện thoại không mở cổng, server không gọi vào app.
- Room là bản làm việc: widget, chuông báo, offline đọc Room. Mất mạng thì app vẫn chạy đủ, chỉ chậm đồng bộ.
- Đồng bộ hai chiều, tăng dần, chạy lại nhiều lần vẫn an toàn.
- Bảng đồng bộ: `boards`, `events`, `reminders`, `event_completions`, `stays` (D-41), `notes` (D-45), theo đúng thứ tự này (cha trước con). `notes` có luật xung đột riêng, app cần làm thêm vài bước: `notes-design-web-and-app.md` mục 3 và 5. Cột và quy tắc dữ liệu theo doc 13; doc này không lặp lại.
- Người dùng được sửa, dời, xoá mềm qua cửa này. Luật "không xoá/dời" chỉ áp cho cửa MCP.

## 2. Luồng

```
 App (Room)                         Agent lịch (HTTPS)                  Supabase
 ─────────                          ──────────────────                  ────────
 1. PUSH: dòng dirty, theo lô  ───▶ kiểm token, kiểm dữ liệu,      ───▶ upsert có điều kiện
                               ◀─── kết quả từng dòng                   (đặt server_updated_at)
 2. PULL: con trỏ từng bảng    ───▶ dòng có server_updated_at > con trỏ ◀── select, phân trang
                               ◀─── trang dữ liệu + con trỏ mới
 3. Áp vào Room (1 transaction/trang) → đặt lại chuông → làm mới widget
```

Mỗi lần đồng bộ: push hết năm bảng lịch, rồi pull hết năm bảng đó; xong mới push và pull `notes`, để lỗi của ghi chú không chặn phần kéo lịch. Push trước để thay đổi của người dùng lên server trước khi kéo về.

## 3. API (đề xuất)

Một tiền tố `/sync/v1`. JSON, UTF-8. Mọi yêu cầu kèm `Authorization: Bearer <token đồng bộ>`.

### 3.1 `POST /sync/v1/push`

- Vào: `{ "table": "events", "rows": [ ... ] }`, tối đa 100 dòng. Mỗi dòng là đủ cột đồng bộ của bảng (doc 13), kể cả dòng đã xoá mềm (có `deleted_at`).
- Server xử lý từng dòng:

| Trường hợp | Kết quả dòng |
|---|---|
| Chưa có trên server | `applied`: chèn |
| Có, `updated_at` gửi lên lớn hơn bản server | `applied`: ghi đè |
| Có, `updated_at` gửi lên nhỏ hơn hoặc bằng | `stale`: không ghi, trả kèm bản server |
| Sai dữ liệu (thiếu trường, giờ kết thúc trước giờ bắt đầu, cha không tồn tại) | `rejected` + mã lỗi. Dòng cha chưa có trên server thì mã phải đúng là `parent_missing` (app dựa vào mã này, mục 4.1) |

- `stays`: thiếu trường là `missing_field`; sai định dạng giờ hoặc màu, ngày không có thật, tên rỗng là `invalid_value`; `end_at` không sau `start_at` là `end_before_start`. Không có `parent_missing`. Chồng giờ với chặng khác vẫn `applied`.
- `notes`: mỗi dòng gửi thêm `base_updated_at`; khác với bảng trên, chỉ `applied` khi nó bằng `updated_at` của bản server (`notes-design-web-and-app.md` mục 3.2).
- Ra: `{ "results": [ { "id", "status", "error"?, "server_row"? } ] }`. Một dòng lỗi không làm hỏng cả lô.
- Server tự đặt `server_updated_at` (mục 5). Server bỏ qua giá trị client gửi cho `server_updated_at`, `user_id`, `source`, `external_id` của dòng đã có (hai cột sau chỉ đặt khi tạo; dòng app tạo có `source = app`).
- Bằng nhau thì bản server thắng, để kết quả xác định.

### 3.2 `GET /sync/v1/pull?table=events&after=<con trỏ>&limit=200`

- Ra: `{ "rows": [ ... ], "next": "<con trỏ>", "has_more": true|false }`, sắp tăng dần theo (`server_updated_at`, `id`). Gồm cả dòng đã xoá mềm.
- Con trỏ là cặp (`server_updated_at`, `id`) mã hoá thành chuỗi; app chỉ lưu và gửi lại, không tự đọc. Dùng cặp để hai dòng cùng mốc thời gian không bị bỏ sót khi cắt trang.
- Con trỏ rỗng: kéo toàn bộ (cài mới, máy mới).

### 3.3 `GET /sync/v1/status`

Kiểm token và kết nối, trả giờ server. App dùng cho nút "Kiểm tra kết nối" và để đo lệch đồng hồ (mục 7).

- Ra: `{ "server_time": <epoch ms UTC> }` (user chốt 2026-12-11; app đã code theo tên này).

### 3.4 Lỗi

| HTTP | Khi nào | App làm gì |
|---|---|---|
| 400 | Sai cấu trúc yêu cầu (bảng lạ, quá 100 dòng) | Dừng lần đồng bộ, ghi log; là lỗi code app |
| 401 | Thiếu, sai hoặc token đã thu hồi | Dừng đồng bộ, báo trong Cài đặt, không thử lại tự động |
| 429, 5xx, mất mạng | Quá tải, Supabase lỗi | Thử lại với backoff, không crash; con trỏ chưa đổi nên không mất gì |

Lỗi từng dòng (`rejected`) nằm trong kết quả 200, xem mục 4.

## 4. Phía app

### 4.1 Push

1. Lấy dòng `dirty = true` theo lô 100, theo thứ tự bảng ở mục 1.
2. Gửi lô; với từng kết quả:
   - `applied`: đặt `dirty = false` chỉ khi `updated_at` của dòng trong Room chưa đổi so với lúc gửi (người dùng có thể sửa tiếp giữa chừng).
   - `stale`: ghi bản server vào Room, `dirty = false` (bản server mới hơn).
   - `rejected`: giữ `dirty = true`, đánh dấu lỗi để không gửi lại vô hạn; hiện số dòng lỗi trong Cài đặt. App lưu dấu lỗi ở bảng cục bộ `sync_rejections` (`table_name`, `row_id`, `updated_at`, `error`); dòng không được gửi lại cho tới khi `updated_at` đổi (người dùng sửa lại). Bảng này không đồng bộ. Ngoại lệ (2026-12-24): dòng có mã `parent_missing` được gửi lại ở mỗi lần đồng bộ, vì khi dòng cha được sửa và lên được thì `updated_at` của dòng con không đổi.
   - Sự kiện nằm gọn trong một ngày: app cắt giờ kết thúc về `23:59` khi nó tràn sang hôm sau, cả lúc lưu lẫn lúc đẩy (2026-12-24).

### 4.2 Pull

1. Con trỏ riêng cho từng bảng, lưu DataStore. Chỉ cập nhật con trỏ sau khi transaction Room của trang đó xong.
2. Mỗi dòng nhận về:
   - Chưa có ở Room: chèn, `dirty = false`.
   - Có, `dirty = false`: ghi đè.
   - Có, `dirty = true`: so `updated_at`; bản mới hơn thắng. Bản Room thắng thì giữ, lần push sau đẩy lên. Ghi log xung đột.
3. Khi ghi đè, giữ nguyên cột chỉ có ở app: `dirty`, `is_triggered`, `notification_id`, và các cột đã hoãn khỏi đích (doc 13 mục 3.6). Không được xoá trạng thái chuông vì một lần pull. Dòng `events` mới không tự bật chuông; chuông bật khi có dòng `reminders` chưa xoá hoặc `is_important` = true, và tắt khi mốc nhắc cuối cùng bị xoá mềm mà sự kiện không quan trọng (doc 13 mục 3.1, D-44).
4. Dòng của chính app vừa push sẽ quay về ở lần pull (đã có `server_updated_at` mới). Cùng `updated_at` thì bỏ qua, không đụng Room.
5. `stays`: ghi thẳng dòng kéo về, không chạy bước kiểm tra chồng giờ của màn nhập. Hai chặng chồng nhau thì vẫn hiện cả hai để chủ sửa.

### 4.3 Sau khi pull có thay đổi

- Sự kiện mới hoặc đổi giờ/nhắc: đặt lại AlarmManager. Mốc nhắc đã lỡ mà sự kiện chưa bắt đầu thì báo ngay một lần. Sự kiện hoặc nhắc nhở bị xoá mềm: huỷ chuông.
- Làm mới 3 widget (2x2, 4x2, 2x1).
- `stays` đổi: chỉ vẽ lại lịch, không đụng chuông và widget.
- Khởi động lại máy hoặc cập nhật app: luồng đặt lại chuông đọc Room (đã có dữ liệu đồng bộ).

### 4.4 Khi nào chạy

1. WorkManager định kỳ 15 phút, ràng buộc có mạng. App đóng và máy nằm yên thì Android dồn việc này lại, nên có thêm báo thức 15 phút một lần đánh thức app để kéo lịch và đặt chuông (2027-01-01).
2. Sau khi người dùng ghi, chờ 2 giây.
3. Khi mở app hoặc app quay lại foreground; app đang mở thì 15 giây một lần (2027-01-01), khoảng 20 yêu cầu mỗi phút mỗi máy, dưới giới hạn 120.
4. Nút "Đồng bộ ngay" trong Cài đặt, kèm lần đồng bộ cuối, trạng thái (đang chạy / lỗi / ổn), số dòng chờ đẩy, số dòng lỗi.

Chỉ một lần đồng bộ chạy tại một thời điểm (WorkManager unique work).

Hệ quả: sự kiện agent tạo qua MCP chậm khoảng 15 phút mới tới điện thoại khi app đóng, khoảng 15 giây khi app mở. Về sau mốc nhắc thì chuông báo ngay lúc về; về sau giờ bắt đầu thì không kêu. User chấp nhận độ trễ này (2027-01-01); đẩy tức thì (Realtime, FCM) để sau.

### 4.5 Chưa có token

App chạy offline như hiện nay, không đồng bộ, không báo lỗi. Dòng vẫn mang `dirty = true` để lần đầu có token sẽ đẩy hết lên.

## 5. Phía agent lịch

- Một lớp kiểm tra dùng chung cho cả hai cửa (kiểu dữ liệu, giờ, khoá ngoại); khác nhau ở quyền: cửa đồng bộ cho sửa/xoá mềm, cửa MCP thì không.
- Ghi qua MCP (`create_event`, `complete_event`) cũng đặt `updated_at` bằng giờ server, trigger đặt `server_updated_at`, nên app kéo về được như mọi thay đổi khác.
- Supabase: trigger đặt `server_updated_at = clock_timestamp()` mỗi lần insert/update, sau khi giữ một khoá ghi chung (`pg_advisory_xact_lock`) tới lúc commit. Dùng `now()` mà không khoá thì hai lần ghi chồng nhau có thể làm con trỏ pull bỏ sót dòng; index (`server_updated_at`, `id`) cho mỗi bảng đồng bộ; unique (`source`, `external_id`) ở `events`.
- Server không ràng buộc hai chặng `stays` chồng giờ. Chủ lùi mốc rời quê và mốc đến Đà Nẵng cùng lúc thì app đẩy hai dòng; dòng tới trước có thể tạm chồng lên bản cũ của dòng kia và bị từ chối oan. App đã chặn lúc nhập.
- Thêm bảng đồng bộ thì đưa server lên trước, app sau: app gặp HTTP 400 (`unknown_table`) là dừng cả lần đồng bộ, sự kiện cũng không về.
- Không xoá cứng ở giai đoạn đầu. Dọn dòng xoá mềm lâu ngày để sau (cần mọi thiết bị đã kéo về trước khi dọn).

## 6. Lần đồng bộ đầu và 10 danh mục mặc định

- Dữ liệu cũ trên điện thoại đã có `dirty = true` (Room v5), nên lần đầu đẩy hết lên.
- Vấn đề (đọc mã 2026-11-21): `SampleDataSeeder.kt` seed 10 danh mục với `updatedAt = now` và `dirty = true`. Cài lại app hoặc máy thứ hai sẽ đẩy bản mặc định có `updated_at` mới hơn, đè tên, màu, ẩn/hiện mà người dùng đã sửa trên server.
- Đề xuất: Supabase seed sẵn 10 danh mục với đúng UUID trong `DefaultBoards.kt` khi tạo DB; app seed cục bộ với `updated_at = 0`, `dirty = false`. Như vậy bản mặc định luôn thua bản server, và lần pull đầu kéo bản thật về.
- Trước khi bật đồng bộ cho bản cài có dữ liệu thật: sao lưu `schedule_database` và bỏ `fallbackToDestructiveMigration(true)` trong `AppDatabase.kt`, để migration lỗi không xoá sạch dữ liệu rồi đồng bộ trạng thái rỗng. Migration Room v5 lên schema đích (doc 13 mục 3.6) viết tay và có test.

## 7. Xung đột và đồng hồ

- Quy tắc theo doc 13: `updated_at` mới hơn thắng, theo cả dòng (không gộp từng cột). Chỉnh hai cột khác nhau ở hai nơi cùng lúc thì một chỉnh sửa mất. Chấp nhận vì chỉ một người dùng.
- `updated_at` của app lấy từ đồng hồ điện thoại; của MCP lấy từ đồng hồ server. Điện thoại lệch giờ nhiều thì xung đột phân xử sai.
- Đề xuất: app đọc giờ server ở `/status`, lệch quá 2 phút thì hiện cảnh báo trong Cài đặt; chưa tự bù lệch.
- Con trỏ pull luôn dùng `server_updated_at` (đồng hồ server), không dùng đồng hồ điện thoại.

## 8. Xác thực và bảo mật

### 8.1 Cấp token cho app (user chốt 2026-11-21)

Agent lịch không có giao diện, nên QR được in ra terminal bằng một lệnh chạy trên laptop.

1. Trong `calendar-agent/`, chạy `node scripts/new-token.mjs sync`. Lệnh gọi agent lịch bằng khoá quản trị, agent lịch sinh token mới, lưu bản băm (không lưu token gốc), trả token về.
2. Lệnh in mã QR ra terminal. QR chứa `{ "url": "<địa chỉ agent lịch>", "token": "<token đồng bộ>" }`.
3. Trong Cài đặt của app: "Kết nối đồng bộ" → mở camera quét QR. App gọi `/sync/v1/status` để thử; thành công thì lưu `url` và token vào Keystore, đánh dấu mọi dòng cần gửi lại (database phía server có thể đã làm mới; dòng server đã có thì trả `stale`, vô hại), chạy lần đồng bộ đầu.
4. Tạo token mới thì token cũ hết hiệu lực ngay (chỉ một token đồng bộ còn sống). Mất máy hoặc lộ token: chạy lại lệnh, quét trên máy mới; máy cũ nhận 401.

Giới hạn:
- Token chỉ hiện trên terminal lúc chạy lệnh, không ghi ra file, không vào log hay git.
- Khoá quản trị dùng để tạo token nằm ở `%USERPROFILE%\.agent-secrets\calendar-agent-admin-key` trên laptop và ở secret `ADMIN_KEY` của Worker (ít nhất 32 ký tự; thiếu thì cửa tạo token đóng); agent chính không giữ nó và web localhost không có trang tạo token.
- Không làm đăng nhập tài khoản (chỉ một người dùng). Không làm nhập tay ở giai đoạn đầu; thêm nếu camera không dùng được.

### 8.2 Quy tắc chung

- Token đồng bộ riêng cho app, khác token MCP của agent chính (doc 12 mục 5). Token đồng bộ chỉ gọi được `/sync/*`; token MCP không gọi được `/sync/*`.
- Giai đoạn đầu không có `user_id` (doc 13 mục 2); sau này thêm thì suy ra từ token, không tin giá trị client gửi.
- App lưu token bằng Keystore hoặc EncryptedSharedPreferences, không để trong `BuildConfig`, không vào git. Thu hồi: đổi token phía server, app nhận 401.
- Chỉ HTTPS. Giới hạn khoảng 120 yêu cầu mỗi phút cho mỗi loại token, tính riêng ở từng trung tâm dữ liệu Cloudflare và chỉ gần đúng; quá thì trả 429. Mục đích là chặn client chạy vòng lặp, không phải chống tấn công.
- Bản release không log nội dung lịch hay token ra Logcat; log đồng bộ chỉ có số dòng đẩy, kéo, xung đột, lỗi.
- Mô tả quyền riêng tư trong app phải sửa: dữ liệu lịch nằm trên server của người dùng (security doc mục 4).

## 9. Liên hệ với `my_schedule/my-schedule-sync-app-tasks.md`

File đó viết trước D-08 (07/11), cho app nối thẳng Supabase. So với doc này:

| Bước trong file | Tình trạng |
|---|---|
| 0 Khảo sát, 1 UUID và cột đồng bộ, 2 xoá mềm và ghi tập trung | Phần lớn đã có ở Room v5 (`EventRepository.kt` đặt `updatedAt`, `dirty`; DAO dùng `softDelete*`) |
| 3 `supabase-kt`, anon key; 4 đăng nhập Supabase, RLS; "Giao ước với phía Supabase" | Bị thay bằng mục 3 và 8 của doc này |
| 5 SyncEngine, 6 khi nào chạy, 7 chuông và widget, 10 nghiệm thu | Còn dùng, đã đưa vào mục 4 và 10 với API của agent lịch |
| 8 luồng AI, 9 bảo mật và dọn dẹp | Còn dùng |

`my_schedule/AGENTS.md` mục 1b đã ghi file đó lỗi thời và cấm làm theo, nên không sửa nội dung. Doc này đã copy sang `my_schedule/docs/agent-chinh/` (2026-11-23).

## 10. Nghiệm thu (Pha 3)

1. Nâng cấp app trên dữ liệu cũ: không mất dữ liệu, khoá ngoại đúng, migration test qua.
2. Thêm sự kiện lúc offline, bật mạng: lên server.
3. Agent chính tạo sự kiện qua MCP: app nhận ở lần đồng bộ sau. Có mốc nhắc thì chuông kêu đúng giờ; không có mốc nhắc và không quan trọng thì không kêu. Tắt chuông đó trong app rồi đồng bộ thì không tự bật lại.
4. Xoá sự kiện ở app: server có `deleted_at`, chuông bị huỷ, thiết bị thứ hai cũng ẩn.
5. Sửa cùng sự kiện ở hai nơi: bản `updated_at` mới hơn thắng, có log xung đột.
6. Đồng bộ hai lần liên tiếp: lần hai không đổi dòng nào trong Room.
7. Đứt mạng giữa lúc pull: lần sau tiếp tục từ con trỏ, không mất, không trùng.
8. Cài lại app, quét QR: kéo đủ dữ liệu, không nhân đôi 10 danh mục, không đè tên/màu danh mục đã sửa.
9. Token sai hoặc bị thu hồi (đã tạo token mới): app báo trong Cài đặt, vẫn dùng offline.
10. Dòng sai dữ liệu: bị `rejected`, các dòng khác vẫn lên; app hiện số dòng lỗi.
11. Thêm "Quê" và "Đà Nẵng" trong app: server có đủ hai dòng; cài lại app và quét QR thì kéo về đủ, đúng màu.
12. Dời mốc chuyển nơi ở (sửa hai chặng liền nhau) lúc offline rồi đồng bộ: cả hai dòng `applied`.
13. Xoá một chặng: server có `deleted_at`, `list_stays` không còn trả về.
14. App chưa có `stays` vẫn đồng bộ bình thường với server mới.

Phía server của ca 11 đến 13 có test trong `calendar-agent/test/sync.test.ts` (2026-12-30); phần trên điện thoại chờ app.

## 11. Việc còn mở

- [x] Cách cấp token cho app: QR in ra terminal bằng lệnh chạy trên laptop, app quét (2026-11-21, mục 8.1).
- [x] Tên lệnh tạo token, cách lưu khoá quản trị (2026-12-25, mục 8.1).
- [x] Nền tảng và ngôn ngữ của agent lịch: Cloudflare Workers, TypeScript (2026-12-23, D-32).
- [x] Trigger: `calendar-agent/migrations/0001_schema.sql` (2026-12-24). Giới hạn tốc độ: Rate Limiting của Cloudflare Workers (2026-12-25, mục 8.2).
- [x] Cách đánh dấu dòng `rejected` trong Room: bảng `sync_rejections` (2026-12-11, mục 4.1).
- [x] Tên trường giờ server ở `/status`: `server_time` (2026-12-11, mục 3.3).
- [x] Seed 10 danh mục ở Supabase và `updated_at = 0` ở app (mục 6): chốt 2026-11-23.
- [x] Ngưỡng cảnh báo lệch đồng hồ 2 phút; chậm đồng bộ 15 phút chấp nhận: chốt 2026-11-23.
- [ ] Đẩy tức thì (Realtime/FCM) cho sự kiện gấp: hoãn, quay lại nếu chậm 15 phút gây trễ chuông thật.
- [ ] Dọn dòng xoá mềm lâu ngày.
- [x] Quy ước múi giờ: giờ Việt Nam (2026-12-11, doc 13 mục 3.1).
- [x] `user_id`: chưa tạo cột ở giai đoạn đầu (theo doc 13, 2026-12-24).
