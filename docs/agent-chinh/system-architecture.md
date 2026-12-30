# Kiến trúc tổng thể

Trạng thái: đã duyệt 2026-11-07; sửa 2026-11-17 theo D-14 (web localhost là giao diện chính, Zalo chỉ là kênh chat từ xa), D-15 (SQLite cục bộ) và D-16 (Python làm lõi, Go cho cổng Zalo); 2026-12-12 sửa theo D-25/D-26 (bỏ Zalo, kênh app qua relay Cloudflare).
Nguồn: tài liệu thiết kế "Dự án Agent của Agent" (03/11/2026) mục 3 đến 6, chỉnh theo quyết định ngày 04/11, 07/11 và 17/11/2026 (xem `.claude/mykit/instruction/DECISIONS.md`).
Mục tiêu, phạm vi và nguyên tắc nằm ở `vision-and-scope.md`; doc này chỉ mô tả cấu trúc.

## 1. Sơ đồ phạm vi 1

```
 Trình duyệt trên laptop                         App Android (khi ra ngoài)     
 http://127.0.0.1:<port>                                  │
   │ chat + bảng job + duyệt                              ▼
   │                                      RELAY [Cloudflare] (không lưu tin)    
   │                                                      │ WSS, token LAPTOP           
   ▼                                                      ▼
 ┌──────────── AGENT CHÍNH = BỘ ĐIỀU PHỐI [Python] (chạy local trên laptop) ──────┐
 │ kênh (web | app)  → xác thực → định tuyến lai → duyệt → job → trả về đúng kênh │
 │ web server chỉ nghe 127.0.0.1; giữ kết nối WSS ra relay                        │
 │ SQLite cục bộ: tin vào, job, trạng thái duyệt, log (không chứa lịch)           │
 └───────┬───────────────────────┬───────────────────────────┬────────────────────┘
         │ OpenAI-compatible     │ tiến trình con, thư mục   │ công cụ MCP
         │                       │ cho phép                  │
         ▼                       ▼                           ▼
     9router               AGENT CODE            AGENT LỊCH (API/MCP, chạy trên mạng)
  (localhost:20128/v1)   codex exec                giữ luật "không xoá/dời"
         │                 trên repo + nhánh git              │
         ▼                                                    ▼
   nhà cung cấp model                                 Supabase (DB lịch duy nhất)
                                                                       ▲
                                                my_schedule (Room ⇄ đồng bộ qua HTTPS)
```

Agent chính là bộ điều phối, chạy trên laptop. Giao diện chính là trang web trên localhost. App Android của agent (`agent-app/`) chỉ để chat qua lại khi chủ ra ngoài, nối qua relay Cloudflare (laptop vẫn bật); chat trên web và trên app làm được cùng một việc. Cổng Zalo và Za-go đã bỏ (D-25, mã cũ ở `zalo_cu/`).

### Ngôn ngữ (D-16)

Mặc định Python cho lõi. Cổng Go đã bỏ cùng Zalo (D-25); hiện không còn thành phần Go.

| Phần | Ngôn ngữ | Lý do |
|---|---|---|
| Lõi agent chính (định tuyến, vòng gọi công cụ qua 9router, duyệt, job, SQLite) | Python | Dễ thử prompt và logic; SDK OpenAI-compatible và MCP sẵn |
| Backend web | Python (cùng tiến trình với lõi) | Không tách thêm tiến trình |
| Giao diện web | HTML/JS | Như nhau với mọi backend |
| Lớp bọc agent code (`codex exec`) | Python | Tiến trình con, timeout, huỷ làm được bằng asyncio; tách sang Go không có lợi |
| Relay | TypeScript (Cloudflare Workers, Durable Object) | Hạ tầng Cloudflare, code dự kiến ở `relay-worker/` (chưa có mã; D-25, D-26) |
| App agent | Kotlin (Android) | App riêng của agent, không liên quan `my_schedule` (D-25) |
| Agent lịch | TypeScript (Cloudflare Workers) | Worker riêng, tách khỏi relay; chưa có mã (D-32) |
| Agent bộ nhớ (phạm vi 2) | Python | Phải so với Mem0, Graphiti (thư viện Python) |

Quy tắc khi gặp phần mới: viết Python; chỉ chuyển sang Go khi thư viện cần dùng chỉ có ở Go, hoặc đo được Python không đủ (hiệu năng, bộ nhớ), và ghi lý do vào `DECISIONS.md`.

### Relay và app (D-25, D-26)

- Relay (`relay-worker/`, chưa có mã): Worker Cloudflare và một Durable Object. Chỉ chuyển khung JSON giữa app và lõi; không lưu, không xếp hàng tin, không hiểu nội dung lệnh. Kiểm token trước khi nâng cấp WebSocket.
- Lõi mở kết nối WSS ra relay (`/v1/laptop`), không nhận kết nối vào. Đứt mạng thì tự nối lại, chờ tăng dần tới tối đa 30 giây.
- Không có logic trên relay hay app: xác thực người gửi, định tuyến, duyệt đều ở lõi Python. App (`agent-app/`) chỉ hiện và gửi lệnh.
- Laptop tắt thì app báo offline. Hợp đồng khung và giao nhận ở `app-channel.md`.

Phạm vi 1 giai đoạn đầu gồm 3 khối: agent chính (kèm web), agent code, agent lịch. Calendar_Asisstant (Gmail, Slack, Teams, Google Chat) hoãn, chưa nối và chưa sửa; sau này sẽ ghi vào agent lịch như một client nữa.

Phạm vi 2 (không vẽ): agent bộ nhớ dự án nối vào log job có cấu trúc của agent chính.

## 2. Thành phần và trách nhiệm

| Thành phần | Trách nhiệm | Không làm |
|---|---|---|
| Agent chính | Bộ điều phối: nhận tin từ mọi kênh, xác thực người gửi, định tuyến, xin duyệt, quản lý job, trả kết quả về kênh đã gửi | Không giữ lịch; không tự ghi khi chưa duyệt |
| Giao diện web | Một phần của agent chính, phục vụ ở `127.0.0.1`: khung chat, xem job và log, duyệt hành động ghi | Không mở ra mạng ngoài; không có logic riêng, chỉ gọi lõi của agent chính |
| Relay và app | Relay (Cloudflare) chuyển khung giữa app và lõi; app (Android) chat, xem job, duyệt khi chủ ra ngoài | Relay không lưu tin, không lọc, không duyệt; mọi logic ở lõi Python |
| 9router | Proxy model cục bộ, API tương thích OpenAI, dự phòng nhiều nhà cung cấp | Không chứa logic nghiệp vụ |
| Agent code | Chạy CLI trên repo cho phép, chỉ đọc mặc định, sửa trên nhánh git riêng | Không đẩy lên nhánh chính |
| Agent lịch | Dịch vụ HTTP/MCP trước DB lịch, chạy trên mạng (không phụ thuộc máy cá nhân bật hay tắt); kiểm tra và áp luật; nhận đẩy/kéo từ my_schedule và gọi công cụ từ agent chính | Không xoá hay dời sự kiện có sẵn |
| Calendar_Asisstant | (Hoãn) Đọc nguồn được cấp phép, trích sự kiện, sau này ghi vào agent lịch | Chưa động đến ở giai đoạn đầu; không quét toàn bộ hộp thư |
| my_schedule | App lịch cá nhân Android; Room là bản sao cục bộ, đồng bộ hai chiều qua API của agent lịch | Không nối thẳng Supabase; không nối trực tiếp với Calendar_Asisstant |
| Supabase | Nguồn sự thật duy nhất cho lịch (Postgres) | Chỉ agent lịch truy cập; agent chính và app không ghi trực tiếp |

## 3. Ranh giới giao diện

Mỗi ranh giới là một điểm thay được mà không sửa phần còn lại.

| Ranh giới | Phía agent chính | Phía kia | Doc chi tiết |
|---|---|---|---|
| Kênh | Giao diện kênh (nhận tin, gửi tin); 2 cài đặt: web và app | Trình duyệt localhost; app Android qua relay (WSS) | `app-channel.md` (nháp); bản Zalo cũ ở `zalo_cu/docs/zalo-channel.md` |
| Model | Client OpenAI-compatible | 9router | `model-gateway-9router.md` (đã duyệt) |
| Công cụ code | Lớp bọc CLI | `codex` (D-20) | `code-agent-invocation-contract.md` |
| Công cụ lịch | Client MCP | Agent lịch | `calendar-agent-mcp-tools.md` (nháp) |

## 4. Luồng chính

Luồng 1 đến 3 giống nhau dù tin đến từ web hay app; kết quả trả về đúng kênh đã gửi.

Hội thoại trên web và trên app tách biệt, không chung ngữ cảnh hay lịch sử chat (D-17; kênh `app`, D-26). Job và log nằm chung SQLite nên bảng job trên web hiện mọi job, kể cả job giao từ app; (D-23, 2026-12-11 và D-25/D-26: yêu cầu duyệt trả lời được ở cả web và app; luật cũ của D-18 đã bị thay). Hành động được làm không cần duyệt vẫn đi qua lớp harness giới hạn phạm vi (D-18).

1. **Lệnh có tiền tố** (`/code`, `/trangthai`...): kênh → xác thực → định tuyến bằng luật, không gọi model → công cụ → kết quả về kênh. Riêng `/lich` đi luồng 2, model lỗi thì mới chạy bằng luật (D-39).
2. **Tin tự nhiên**: xác thực → model qua 9router chọn công cụ và tham số → nếu là hành động ghi thì xin duyệt → duyệt (nút trên web hoặc app, hoặc `/duyet <mã>` trong chat app) → thực thi → kết quả về kênh.
3. **Job code**: tạo job (mã riêng, lưu SQLite) → `codex exec` chạy nền trong thư mục cho phép → tóm tắt ngắn về kênh; bản đầy đủ lưu file log, xem được trên web.
4. **Lịch tự động** (hoãn): Gmail/Slack... → Calendar_Asisstant → agent lịch (kiểm trùng, gắn cảnh báo) → Supabase. Chưa làm ở giai đoạn đầu.
5. **Đồng bộ app**: my_schedule đẩy thay đổi từ Room lên và kéo dữ liệu mới về qua API của agent lịch (HTTPS) ⇄ Supabase, xung đột lấy bản `updatedAt` mới hơn. Luật "không xoá/dời" chỉ kiểm ở agent lịch.
6. **Khung app sai token hoặc không hợp lệ**: relay trả 401 (không nâng cấp WebSocket) hoặc `error` (`bad_frame`, `too_large`); lõi không xử lý.

## 5. Sở hữu dữ liệu

| Dữ liệu | Nơi giữ | Chủ sở hữu |
|---|---|---|
| Sự kiện, bảng, nhắc nhở, hoàn thành | Supabase (bản sao Room trên điện thoại) | Agent lịch |
| Tin vào, job, trạng thái duyệt, log | SQLite cục bộ trên laptop (D-15) | Agent chính |
| Token relay (`LAPTOP_TOKEN`, `APP_TOKEN`) | Secret của Worker; lõi đọc file ngoài repo (`%USERPROFILE%\.agent-secrets\`); app giữ trong Android Keystore | Agent chính; relay; app |
| Token OAuth Gmail/Slack... | Phía Calendar_Asisstant | Calendar_Asisstant |
| Log từng job (đầy đủ) | File trên máy | Agent chính |

Đồng bộ chỉ áp cho `events`, `boards`, `reminders`, `event_completions`, `stays` (nơi ở, D-41). `holidays` và `weather_forecasts` sinh lại được nên không đồng bộ. Bảng `events` thêm `source` và `external_id`.

## 6. Ranh giới tin cậy

- Tin cậy: người dùng trên laptop qua web ở `127.0.0.1`; app đã ghép bằng QR với `APP_TOKEN` (D-26); thư mục dự án trong danh sách cho phép.
- Web chỉ nghe `127.0.0.1`, không mở ra mạng. Vẫn phải chặn trang web lạ trong trình duyệt gọi vào localhost (kiểm `Origin`/`Host`, token phiên). Chi tiết ở `security-and-threat-model.md`.
- Không tin cậy (chỉ là dữ liệu, không bao giờ là lệnh): nội dung tin nhắn, email, file trong repo, kết quả từ nguồn ngoài.
- Mọi hành động ghi (code, lịch, đẩy git) đi qua duyệt trên web hoặc app. Luật chi tiết ở `security-and-threat-model.md` và `approval-and-permissions.md` (nháp).

## 7. Điểm nối phạm vi 2

Log job có cấu trúc (mã job, dự án, task, thời điểm, kết quả, commit) là điểm nối để agent bộ nhớ nạp lại sau này. Phạm vi 1 chỉ cần ghi log đúng cấu trúc.

## 8. Việc còn mở

- [x] my_schedule đồng bộ qua API của agent lịch, không nối thẳng Supabase (chốt 2026-11-07, ISS-001).
- [x] Agent lịch là dịch vụ chạy trên mạng, không chạy trên máy cá nhân (chốt 2026-11-07, ISS-002). Nền tảng: Cloudflare Workers (chốt 2026-12-23, D-32).
- [x] Giao diện chính là web localhost; Zalo chỉ là kênh chat từ xa (chốt 2026-11-17, D-14; 2026-12-12 D-25: kênh từ xa là app qua relay).
- [x] Job và log: SQLite cục bộ trên laptop (chốt 2026-11-17, D-15).
- [ ] Calendar_Asisstant: hoãn, chưa động đến (ISS-003). Làm lại sau khi 3 khối đầu chạy được.
- [x] Ngôn ngữ: Python làm lõi; phần mới mặc định Python (chốt 2026-11-17, D-16; cổng Go đã bỏ 2026-12-12, D-25).
- [x] Ngôn ngữ agent lịch: TypeScript trên Cloudflare Workers (chốt 2026-12-23, D-32).
- [x] Chat trên web và trên app tách biệt, không liên quan nhau (chốt 2026-11-17, D-17; áp cho app 2026-12-12, D-26).
- [x] Bảng job trên web hiện mọi job; duyệt ở cả web và app (D-23, D-25, D-26); hành động không cần duyệt vẫn bị bọc harness (chốt 2026-11-17, D-18).
- [x] Agent code chỉ dùng Codex (D-20, 2026-11-24).
- [x] Codex dùng tài khoản ChatGPT chủ đã đăng nhập sẵn (2026-11-25); kiểm khi chạy thử thật.
- [x] Tin gửi lúc agent tắt: relay không lưu, app báo offline; app bù bằng `history` (2026-12-12, D-26).
- [ ] Bảo mật relay ngoài token: làm sau, theo chốt của user (D-25).
