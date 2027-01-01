# Bàn giao tạm cho repo `Agent`: chuông nhắc và tự đồng bộ

Viết 2027-01-01 từ dự án app `my_schedule`. Người đọc: trợ lý code của repo `D:\py\git\Agent`.
**File tạm:** làm xong mục 2 và 3 thì xoá file này, và bỏ dòng nhắc tới nó trong `.claude/mykit/instruction/TASK_STATE.md` của app (task 24).
Số dòng và tên hàm bên `Agent` đọc ngày 2027-01-01, lúc repo đang có thay đổi chưa commit; đối chiếu lại với mã hiện tại trước khi sửa.

## 1. Bên app đã làm

Đã có code, 259 test, lint và build qua. **Chưa cài lên điện thoại, chưa chạy với agent lịch thật.**

| Phần | App giờ chạy thế nào |
|---|---|
| Chuông mặc định tắt (user chốt 2027-01-01, thay phần `has_reminder` của D-24) | Sự kiện mới kéo về **không tự kêu nữa**. Chỉ kêu khi có dòng trong bảng `reminders`, hoặc `is_important = true` |
| Tắt chuông ở một máy | Máy khác cũng tắt: kéo về dòng `reminders` đã xoá mềm, không còn mốc nào và không phải sự kiện quan trọng thì tắt |
| App đang mở | Đồng bộ 15 giây một lần (`sync/LiveSync.kt`), khoảng 20 yêu cầu/phút mỗi máy, giới hạn của Worker là 120 |
| Sau khi user sửa trong app | Đẩy lên sau 2 giây (trước là 5) |
| App đóng, máy nằm yên | Báo thức đánh thức app 15 phút một lần để kéo lịch và đặt chuông (`sync/SyncAlarmReceiver.kt`). User chấp nhận độ trễ này |
| Lịch về máy khi mốc nhắc đã lỡ mà chưa tới giờ | Báo ngay một lần |

API `/sync/v1` không đổi. Lý do từng quyết định: `.claude/mykit/instruction/DECISIONS.md` của app, hai mục ngày 2027-01-01.

## 2. Bên `Agent` cần làm: gửi mốc nhắc

**Vì sao gấp:** `create_event` không có trường mốc nhắc, và `agent-core` cũng không gửi `is_important`. Với bản app mới, mọi sự kiện agent chính thêm đều về máy nhưng không kêu, kể cả khi user nhắn "nhắc mình 17h họp".

Kết quả user muốn: nhờ nhắc thì có chuông; đi làm, đi học, đánh cầu... không nhờ thì không.

### 2.1 Agent lịch (`calendar-agent/`)

1. **Migration mới** (`0007_...sql`, không sửa `0004` vì đã chạy trên server): thay hàm `tool_create_event`. Khi `p_event` có `remind_before_minutes` thì chèn thêm một dòng `reminders` cho sự kiện vừa tạo, trong cùng transaction: `id` = `gen_random_uuid()`, `event_id`, `remind_before_minutes`, `updated_at` = `ms`.
   - Nhánh gọi lại với cùng `source` + `external_id` vẫn trả bản cũ, không thêm dòng nhắc thứ hai và không bật lại nhắc user đã tắt.
   - Không có trường đó thì không tạo dòng nhắc.
2. **`src/mcp-server.ts`, công cụ `create_event`:** thêm `remind_before_minutes` tuỳ chọn, số nguyên từ 0. Đề xuất tối đa 1440 (1 ngày), khớp mức lớn nhất app cho chọn (5, 10, 15, 30, 60, 1440 phút; số khác app vẫn nhận).
3. Nên trả mốc nhắc trong kết quả để agent chính báo lại đúng cho user.
4. **Test:** có mốc nhắc thì kéo `reminders` ra đúng một dòng; không có thì không có dòng nào; gọi lại không nhân đôi; giá trị âm hoặc quá lớn bị từ chối.

### 2.2 Agent chính (`agent-core/`)

1. **`calendar_tools.py`, công cụ `create_event`:** thêm tham số số phút nhắc trước. Mô tả nên nói rõ: chỉ gửi khi chủ nhờ nhắc hoặc báo chuông; nhờ nhắc mà không nói bao lâu thì 15; không nhờ thì bỏ trống, không hỏi lại.
2. **`read_call`, `same_call_key`:** đọc và kiểm giá trị. Cân nhắc cho mốc nhắc vào `same_call_key`, vì hai lời gọi khác mốc nhắc là hai yêu cầu khác nhau.
3. **`calendar_commands.py`, `request_event`:** đưa vào `event`, và ghi vào câu xin duyệt (ví dụ "nhắc trước 15 phút") để user thấy trước khi duyệt.
4. **Lệnh gõ `/lich thêm`:** cần user chọn có thêm cú pháp nhắc không. Chưa có thì lệnh này luôn tạo sự kiện không chuông.
5. **Test mẫu:** "17h họp, nhắc mình" → 15; "nhắc trước 1 tiếng" → 60; "mai 8h đi làm" → không có mốc nhắc.

### 2.3 Thứ tự đưa lên

Chạy migration → deploy Worker → bật bản `agent-core` mới. Gửi trường mới tới Worker cũ thì mốc nhắc có thể bị bỏ qua hoặc bị từ chối.

## 3. Tài liệu bên `Agent` cần sửa

Bản gốc ở `docs/` của repo `Agent`; app không tự sửa bản chép. Sửa xong thì chép lại sang `docs/agent-chinh/` của app.

| File | Chỗ cần sửa |
|---|---|
| `calendar-agent-mcp-tools.md` | `create_event`: thêm `remind_before_minutes`; bỏ câu "app tự bật chuông mặc định 15 phút" |
| `calendar-data-model.md` | Mục 3.1, đoạn `has_reminder`, và dòng tương ứng ở mục 7: mặc định tắt, bật khi có `reminders` hoặc `is_important` |
| `calendar-sync-my-schedule.md` | Mục 4.2 bước 3 (bỏ "đặt `has_reminder = true`"); mục 4.4 (thêm nhịp 15 giây khi app mở và báo thức khi app đóng); mục 10 ca 3 (chỉ kêu khi sự kiện có mốc nhắc) |
| `glossary-and-decisions.md` | D-24: phần `has_reminder` đã bị thay; thêm quyết định mới |

`docs/agent-chinh/` của app còn thiếu cả các cập nhật từ D-42, nên chép lại một lần cho đủ.

## 4. Cần biết thêm

- **Hỏi thời tiết trong app:** `TASK_STATE.md` bên `Agent` ghi user báo đã xong. Trong mã app, chat AI **chưa có** phần trả lời thời tiết; app chỉ có khung dự báo trên lịch và widget. Cần hỏi lại user.
- **Sự kiện cả ngày có mốc nhắc:** không có giờ bắt đầu thì app tính mốc nhắc từ 08:00.
- **Code app chưa push** lúc viết file này. Đọc trực tiếp ở `C:\Users\ADMIN\AndroidStudioProjects\my_schedule`.

## 5. Nghiệm thu chung, sau khi cả hai bên xong

1. Nhắn agent chính "17h hôm nay họp, nhắc mình", duyệt, không mở app → trong khoảng 15 phút lịch về máy, 16:45 chuông kêu.
2. Nhắn "mai 8h đi làm", duyệt → lịch về máy, không kêu.
3. Tắt chuông của sự kiện ở ca 1 trong app, đợi đồng bộ → không kêu, và không tự bật lại.

Các bước thử phía app: ca 14g, 14h, 14i ở `docs/testing-acceptance.md`.
