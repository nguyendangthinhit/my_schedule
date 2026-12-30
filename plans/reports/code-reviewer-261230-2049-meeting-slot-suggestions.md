# Review bước 2: gợi ý giờ họp (chưa commit)

Ngày 2026-12-30. Chỉ đọc code, không chạy Gradle, không sửa code. Các ca có dấu (*) đã mô phỏng lại thuật toán bằng script Python rời, không phải chạy code Kotlin.

Kết luận: không có lỗi mất dữ liệu. Có 3 lỗi mức Cao nên sửa trước khi commit, 6 lỗi Trung bình.

Đường dẫn gốc: `app/src/main/java/com/example/`.

## Cao

### C1. Dời lịch: app gợi ý lại đúng giờ cũ
`viewmodel/AIChatViewModel.kt:583-585`
- Lịch sắp xoá được bỏ khỏi danh sách bận, nhưng giờ cũ của nó không vào `exclude`.
- Ca (*): "Họp cũ" 31/12 09:00-10:00, "dời sang giờ khác", AI gửi `delete_json ["E1"]` và `find_slots_json` 31/12 đến 02/01, `exclude: []`. Kết quả: "Phù hợp nhất" là 31/12 09:00-10:00, đúng giờ cũ.
- Prompt chỉ bảo AI điền `exclude` bằng giờ "đã gợi ý", nên AI không có lý do điền giờ cũ.
- Test `moving a meeting...` không bắt được: chỉ kiểm thẻ khác null.
- Sửa: thêm `startTime` của các lịch trong `toDelete` vào `request.exclude` trước khi gọi `find`.

### C2. `AiDateParser` đọc sai ngày mà không cảnh báo (lỗi hồi quy)
`util/AiDateParser.kt:19`
- `filter { isDigit }` gộp mọi chữ số trong một phần. Code cũ trả null với dạng có gạch ngang và hiện cảnh báo "Không đọc được ngày".
- Ca (*):
  - `"2026-11-02 (Thứ 2)"` thành **22/11/2026** ("02" + "2").
  - `"Thứ 2, 2026-11-02"` thành **năm 22026**.
- Ảnh hưởng `schedule_json` (mục đã tick sẵn, sai ngày) và `from`/`to` của `find_slots_json`.
- Sửa: dùng regex lấy đúng `\d{4}-\d{1,2}-\d{1,2}` hoặc `\d{1,2}[/-]\d{1,2}([/-]\d{2,4})?`, có ranh giới số; giới hạn năm hợp lý.

### C3. Lịch dán vào bị tách sang hai năm (lỗi hồi quy)
`util/AiDateParser.kt:8-14`, gọi ở `viewmodel/AIChatViewModel.kt:903` (nhánh AI lỗi) và `:740`
- Mốc 60 ngày xét từng dòng riêng, không xét cả danh sách.
- Ca (*): ngày 02/01/2027 dán đúng lịch trong `ParsePastedScheduleTest`: `Thứ 2 (02/11)` thành **02/11/2027**, `Thứ 3 (03/11)` thành 03/11/2026. Ngày 30/12/2026, `Thứ 2 (26/10)` thành 26/10/2027 còn `02/11` là 2026.
- Sửa: tiêu đề đã có thứ, chọn năm khớp thứ (26/10/2026 đúng là thứ Hai); không có thứ thì chọn một năm cho cả danh sách, tăng năm khi tháng quay vòng.

## Trung bình

### T1. Khung giờ người dùng nêu bị buổi cắt mất
`util/SlotFinder.kt:98-103`
- Chú thích dòng 94 và plan nói khung người dùng nêu được ưu tiên, nhưng code lấy phần giao.
- `dayParts [MORNING]`, 06:00-09:00: chỉ còn 08:00-09:00, mất 6h và 7h.
- `[EVENING]`, `endBefore 23:00`: vẫn dừng ở 22:00.
- `startAfter 22:00` không có `endBefore` ("sau 10h tối"): khung 22:00-22:00, luôn rỗng. `endBefore 08:00` không có `startAfter` cũng rỗng.
- Sửa: có đủ hai đầu thì dùng thẳng khung đó; thiếu một đầu mà vượt mốc 8h/22h thì nới mốc.

### T2. Hai buổi liền nhau không được gộp
`util/SlotFinder.kt:100-103`
- `[MORNING, AFTERNOON]`, 480 phút, lịch trống (*): báo "không còn khung nào đủ 8 tiếng", trong khi 08:00-18:00 trống. Với 60 phút thì không bao giờ có 11:30-12:30.
- Sửa: gộp các khung chạm nhau trước khi sinh ứng viên.

### T3. `from` cũ bị đẩy sang năm sau dù `to` vẫn đúng
`viewmodel/SlotRequestParser.kt:60-66, 82-85`
- Hôm nay 30/12/2026, "trong năm nay", AI gửi `2026-01-01` đến `2026-12-31` (*): `from` thành 01/01/2027, `to` bị kéo theo. App chỉ tìm ngày **01/01/2027**, bỏ 30 và 31/12.
- "Quý này" (`2026-10-01` đến `2026-12-31`): tìm ngày 01/10/2027.
- Sửa: nếu `to` đọc nguyên văn không ở quá khứ thì chỉ nâng `from` lên hôm nay, không đổi năm.

### T4. Câu AI hỏi lại vẫn có thể thành thẻ lịch tick sẵn
`viewmodel/AIChatViewModel.kt:847-852`
- Chỉ bỏ dòng có `?` hoặc phần sau bắt đầu bằng `)`. Câu hỏi nhiều dòng vẫn lọt.
- Ca (*): người dùng "xếp lịch họp với Bạn", AI đáp "Bạn chọn buổi nào?" rồi xuống dòng `- Sáng 8h-12h (ở quê)`. Ra sự kiện "(ở quê)" 08:00-12:00 hôm nay, tick sẵn. `- 31/12: 09:00 - 22:00 ở Đà Nẵng` ra "ở Đà Nẵng", ngày hôm nay.
- Prompt mới yêu cầu AI kèm nơi ở theo ngày khi hỏi, nên dạng này dễ gặp hơn.
- Sửa: cả câu trả lời có `?` và không có khối dữ liệu thì tắt fallback.

### T5. "Giờ khác" vẫn chồng lên giờ đã gợi ý
`util/SlotFinder.kt:90`
- Chỉ loại khung chứa giờ bắt đầu cũ. Họp 120 phút, đã gợi ý 02/01 19:00-21:00, xin giờ khác (*): ra 02/01 **20:00-22:00**.
- Test hiện tại chỉ thử 60 phút nên qua.
- Sửa: loại khung giao với `[x, x + durationMinutes)`.

### T6. Prompt mâu thuẫn, và một buổi họp có thể thêm hai lần
`viewmodel/AIChatViewModel.kt:448`, `viewmodel/SlotRequestParser.kt:31-41`
- Dòng 448: dời lịch = `delete_json` + `schedule_json`. Khối mới: chưa có giờ thì không xuất `schedule_json`. Dời mà chưa nêu giờ thì hai luật ngược nhau. Cần thêm: "dời mà chưa nêu giờ thì `delete_json` + `find_slots_json`".
- Phạm vi "họp, hẹn, việc chưa nêu giờ" cũng trùm lên luật "lên lịch đủ 100% danh sách". "Xếp lịch ôn 3 môn tuần này" có thể ra một khối tìm giờ và mất 2 môn. Nên ghi rõ: chỉ dùng cho MỘT buổi.
- AI gửi cả hai khối thì app hiện cả hai thẻ, thêm được cả hai. Tương tự: "giờ khác đi" tạo thẻ mới nhưng thẻ cũ vẫn bấm được; "chọn cái thứ hai" có thể ra thêm một thẻ `schedule_json`. Luật "chỉ một" hiện chỉ đúng trong từng thẻ.

## Thấp
- `AIChatViewModel.kt:334`: thẻ dời lịch, bấm "Thêm" trước khi xác nhận xoá thì báo "vừa có lịch Họp cũ". Không sai dữ liệu nhưng khó hiểu; nên nhắc xác nhận xoá trước.
- `SlotRequestParser.kt:19,46-48`: AI quên thẻ `find_slots_json` (gửi khối ```` ```json {...} ````) thì JSON thô hiện ra trong chat, không có thẻ, không cảnh báo.
- `SlotRequestParser.kt:67,87-92`: `"90 phút"` thành 60 phút; `"9h"` thành null, bỏ khung giờ mà không báo. `exclude` dạng `2026-12-31 14:00` (dấu cách) bị bỏ qua.
- `SlotFinder.kt:34,50`: khoảng quá 31 ngày bị cắt im lặng, nhưng câu báo vẫn là "đã kín trong khoảng này".
- Mở lại app: chỉ lưu phần chữ, nên còn câu "chọn một giờ bên dưới" mà không có thẻ, và AI không còn biết giờ đã gợi ý. Giống cách thẻ cũ đang làm.

## Phần đã xem và ổn
- Nơi ở: khoảng nửa mở, mốc 2 tiếng (đúng 11:00 thì được), gộp chặng liền cùng nơi, chặng đã xoá mềm bị lọc ở DAO.
- Khung giờ không tràn qua nửa đêm; "cách hiện tại 1 tiếng" đúng; ngày lễ không tính bận.
- Bấm đúp cùng một thẻ: `takeSlot` chạy đồng bộ trên luồng chính, lần hai trả null. Lịch đổi trong lúc chờ AI được kiểm lại khi bấm.
- Khối hỏng hoặc bị cắt: có báo, không hiện JSON.
- `delete_json` tách trước nên không ảnh hưởng luồng xoá cũ.
- Năm: "3/1" gõ 30/12/2026 ra 2027; `to` ghi nhầm 2026-01-03 được sửa đúng.
- Test mới không phụ thuộc ngày chạy (dùng ngày cố định hoặc hôm nay + 7). Chỉ có rủi ro rất nhỏ nếu chạy đúng lúc nửa đêm.

## Test nên thêm
Dời lịch không ra giờ cũ (C1); ngày kèm chữ (C2); dán lịch ngày 02/01/2027 (C3); khung giờ + buổi (T1); sáng + chiều 8 tiếng (T2); `from` cũ, `to` đúng (T3); câu hỏi nhiều dòng (T4); "giờ khác" với 120 phút (T5).

## Câu hỏi cho user
1. Sự kiện cả ngày (không có giờ) được đọc thành 00:00-23:59 (`ScheduleViewModel.kt:383-392`), nên một mục như "Hạn nộp báo cáo" chặn hết giờ họp của ngày đó. Có muốn vậy không? Plan chỉ nói ngày lễ không tính bận.
2. Khi có thẻ giờ mới cho cùng buổi họp, có khoá thẻ cũ không?

**Status:** DONE_WITH_CONCERNS
