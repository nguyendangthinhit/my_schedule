# Thay đổi D-25, D-26 (bỏ Zalo, kênh app qua relay) và ảnh hưởng tới `my_schedule`

Ngày: 2026-12-12. Viết ở repo `Agent` (bản gốc `docs/change-impact-d25-d26-on-my-schedule.md`), copy sang `my_schedule/docs/agent-chinh/` để AI bên app đọc. Đối chiếu với `my_schedule` commit `550e5c5` (đã pull 2026-12-12).

**Tóm tắt cho AI bên `my_schedule`: phần đồng bộ lịch không đổi; không có việc code bắt buộc.** Chỉ có doc copy được cập nhật, một câu cũ trong `AGENTS.md` mục 1b cần user sửa, và vài điều không được làm (mục 5).

## 1. Đã thay đổi gì ở hệ thống Agent

| Quyết định | Nội dung |
|---|---|
| D-25 | **Bỏ hẳn kênh Zalo.** Lý do: tài khoản Zalo phụ cho bot phiền (xác thực, luật Zalo, dùng bất tiện); cổng Zalo viết bằng Go bị Smart App Control của Windows chặn chạy. Mã Zalo cũ cất ở `Agent/zalo_cu/`, không dùng nữa. |
| D-25 | **Kênh từ xa mới: một app Android riêng của agent** (gọi tắt "app agent", Kotlin), **không liên quan `my_schedule`**. App agent nói chuyện với agent chính qua một **relay trên Cloudflare Workers**; agent chính (lõi Python trên laptop) tự mở kết nối ra relay, không mở cổng nhận kết nối vào. Web localhost vẫn là giao diện chính. |
| D-25 | `my_schedule` vẫn là app riêng, agent lịch vẫn riêng. Sau này app agent và `my_schedule` có thể liên kết (quét QR, hoặc gọi trực tiếp khi cùng một điện thoại), **chưa có đặc tả, chưa làm**. |
| D-26 | Thiết kế kênh app: hội thoại app tách khỏi web; xác thực bằng 2 token cố định trong secret của relay, app agent nhận token bằng quét QR trên web localhost; relay không lưu tin (laptop tắt thì app agent báo offline); mã ở `Agent/relay-worker/` và `Agent/agent-app/`. Đặc tả: `Agent/docs/app-channel.md` (không copy sang đây vì `my_schedule` không cần). |

Hệ thống sau thay đổi:

```
App agent (Android, mới) ──WSS──▶ Relay (Cloudflare Worker) ◀──WSS── Agent chính (laptop) ──MCP──▶ Agent lịch (Supabase)
                                                                                                        ▲
                                                                    my_schedule ──HTTPS /sync/v1────────┘  (không đổi)
```

Tiến độ phía Agent (2026-12-12): lõi đã gỡ Zalo; relay đã code và test tại máy, **chưa deploy**; kênh app trong lõi và app agent **chưa có mã**. Agent lịch (Pha 3) chưa bắt đầu, lịch Pha 3 không đổi (08/01 – 24/01/2027).

## 2. Những gì KHÔNG đổi với `my_schedule`

- Agent lịch là dịch vụ trên mạng, Supabase là nguồn duy nhất của lịch (D-08, D-11).
- API đồng bộ `/sync/v1` (push, pull, status), con trỏ, xoá mềm, quy tắc `updated_at`: doc `calendar-sync-my-schedule.md` (doc 14) **không sửa chữ nào**.
- Mô hình dữ liệu `calendar-data-model.md` (doc 13): **không sửa chữ nào**. Giờ Việt Nam, `description`/`reminder_note`, `has_reminder` theo D-24 giữ nguyên.
- Cấp token đồng bộ bằng QR in ra terminal trên laptop (doc 14 mục 8.1): không đổi.
- Luật "app không mở cổng chờ kết nối; agent chính không gọi thẳng vào app; mọi thứ đi qua agent lịch" (`AGENTS.md` mục 1b): không đổi.
- Trợ lý AI riêng trong `my_schedule` (Gemini/Groq, lịch sử chat Room v8): không liên quan app agent, giữ nguyên.

## 3. Doc copy trong `docs/agent-chinh/` đã cập nhật

| File | Thay đổi |
|---|---|
| `glossary-and-decisions.md` | Thêm D-25, D-26; các quyết định cũ có phần Zalo (D-02, D-03, D-14, D-16, D-17, D-18, D-23) được ghi chú "đã thay bởi D-25", không xoá lịch sử; thuật ngữ Zalo/cổng Zalo/Za-go ghi "(đã bỏ)"; thêm thuật ngữ "App agent", "Relay". |
| `system-architecture.md` | Sơ đồ: hộp Zalo/cổng Go thay bằng app agent + relay; bảng ngôn ngữ bỏ Go, thêm TypeScript (relay) và Kotlin (app agent). Vị trí của agent lịch và `my_schedule` không đổi. |
| `calendar-agent-mcp-tools.md` | Chỉ mục 6 (phía agent chính): hành động ghi lịch chờ duyệt bằng nút trên web hoặc app agent, hoặc `/duyet <mã>` trong chat app agent (trước đây: trên Zalo). Công cụ MCP, tham số, kết quả không đổi. |
| `change-impact-d25-d26-on-my-schedule.md` | File này. |

`calendar-data-model.md` và `calendar-sync-my-schedule.md` giống hệt bản gốc, không cần copy lại.

## 4. Điểm đã đối chiếu với code `my_schedule` (commit `550e5c5`)

| Chỗ trong code | Kết luận |
|---|---|
| `sync/SyncQrPayload.kt` chỉ nhận `url` bắt đầu bằng `https://` | QR của app agent có dạng `{"v":1,"url":"wss://...","token":"..."}`, sẽ bị từ chối (lỗi "phải dùng HTTPS"). Thêm nữa app gọi `/sync/v1/status` trước khi lưu token. **Không cần sửa.** Tuỳ chọn: nếu QR có trường `v` thì báo "Đây là mã của app agent, không phải mã đồng bộ lịch" cho dễ hiểu. |
| `models/Event.kt` `sourceLabelOf` (nhánh `else` viết hoa chữ đầu; test dùng `"zalo"` làm ví dụ) | Agent chính không còn nhận tin Zalo nên sẽ không tạo sự kiện `source = "zalo"`. Hàm chung, **không cần sửa**. |
| Room v8: bảng `ai_conversations`, `ai_chat_messages` | Bảng cục bộ, không đồng bộ: không mâu thuẫn doc 13 (doc 13 chỉ nói bảng đồng bộ). |
| Bỏ nạp lịch mẫu (`SampleDataSeeder`) | Khớp doc 14 mục 6 (10 danh mục do `AppDatabase` tạo với `updated_at = 0`, không đẩy dữ liệu demo lên server). |

## 5. Việc cần làm ở `my_schedule`

- [ ] AI bên app: `git pull`, đọc file này và 3 file đã cập nhật ở mục 3.
- [ ] **User** sửa `AGENTS.md` mục 1b, gạch đầu dòng "Agent chính" (AI không tự sửa `AGENTS.md`). Câu hiện tại: "điều phối, chạy local, có web localhost và kênh Zalo, đọc được Gmail và trích sự kiện từ đó." Câu đề xuất: "điều phối, chạy local, có web localhost và app agent riêng (Android, nối qua relay Cloudflare, D-25), đọc được Gmail và trích sự kiện từ đó. App agent không phải `my_schedule`."
- [ ] Không có thay đổi code bắt buộc. (Tuỳ chọn, ưu tiên thấp: thông báo QR ở mục 4.)

Không được làm (để không lệch thiết kế):
- Không thêm bất cứ thứ gì về Zalo vào `my_schedule`.
- Không nối `my_schedule` vào relay, không dùng token relay, không gọi thẳng agent chính.
- Không gộp chat của app agent vào trợ lý AI của `my_schedule`, và không tự làm phần liên kết hai app; khi cần liên kết, repo `Agent` sẽ gửi đặc tả mới sang `docs/agent-chinh/`.

## 6. Câu hỏi mở (user trả lời ở repo `Agent` khi tới lúc)

- Liên kết app agent ⇄ `my_schedule`: quét QR hay gọi trực tiếp (Android intent) khi cùng máy; dữ liệu nào đi qua (chỉ mở màn hình lịch, hay đọc lịch)? Chưa chốt; ít nhất sau khi app agent chạy được.
