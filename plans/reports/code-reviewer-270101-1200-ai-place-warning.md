# Review: cảnh báo sai nơi cho lịch AI đề xuất, chỉ gửi nơi ở khi cần (chưa commit)

Ngày 2027-01-01. Chỉ đọc code, không chạy Gradle, không sửa code. Ca có dấu (*) đã chạy bằng script Python: luật từ khoá là bản chép lại sang Python, phần bản gốc gọi thẳng `calendar_place_note.py`. Chưa chạy code Kotlin.

Kết luận: luật so nơi ở khớp bản gốc ở các ca chính, không chặn, không bỏ tick. 1 lỗi Cao (gửi nơi ở khi không cần), 5 Trung bình, 6 Thấp.

Đường dẫn gốc: `app/src/main/java/com/example/`.

## Cao

### C1. Từ khoá bỏ dấu khớp cả chữ rất thường gặp, nên vẫn gửi nơi ở cho AI
`util/AIScheduleContextHelper.kt:121-127`
- Mỗi từ được thêm bản không dấu, và bản đó cũng khớp trong câu viết có dấu.
- (*) Nơi ở tên "Nhà", tin "thêm lịch gym 7h mai nha": "nha" khớp, gửi toàn bộ nơi ở. "làm bài tập về nhà lúc 8h" cũng vậy.
- (*) Mọi người dùng gõ không dấu: "chuyen lich gym sang mai" (chuyển, khớp "chuyến"); "viec gap, them deadline mai" (gấp, khớp "gặp").
- Một tin khớp còn kéo theo hai tin sau của người dùng.
- Sửa: chỉ dùng bản không dấu khi cả tin không có dấu; bỏ bản không dấu của "chuyến", "gặp" (thêm cụm "chuyen di", "gap mat"). Tên nơi "Nhà" thì đòi cụm "ở nhà", "về nhà" và loại "bài tập về nhà".

## Trung bình

### T1. Kết quả so nơi ở vẫn tới AI qua câu "không còn giờ trống"
`util/SlotFinder.kt:54` → `viewmodel/AIChatViewModel.kt:600, 606` → `textForModel`
- Ca: ở Quê cả tuần, AI gửi `find_slots_json` offline, `place: "Đà Nẵng"`. Tin trả lời có "đều lúc bạn không ở Đà Nẵng, hoặc sát lúc đổi nơi ở", được lưu và gửi lại ở lượt sau.
- Có từ trước thay đổi này, nhưng trái yêu cầu 2 và câu "kết quả so không gửi cho AI" vừa ghi ở `DECISIONS.md`.
- Sửa: `textForModel` dùng câu trung tính ("App không tìm được giờ phù hợp"), câu đầy đủ chỉ hiện cho người dùng. Lịch sử mở lại từ Room cũng phải dùng câu trung tính. Hoặc ghi rõ đây là ngoại lệ.

### T2. Danh sách dán vào (khi AI lỗi) bỏ qua địa điểm dù đã đọc được
`viewmodel/AIChatViewModel.kt:972`
- Chỉ đặt `isOnline = false`, không đưa `location` vào so. Bản gốc coi địa điểm trùng tên nơi ở là `place`.
- Ca: đang ở Đà Nẵng, dán "- Họp nhóm, Đà Nẵng — 09:00–10:00". App báo "Lúc đó bạn ở Đà Nẵng, bạn xem lại địa điểm". (*) Bản gốc không báo gì.
- Ca: "- Họp nhóm, Google Meet — 19:00–20:00" bị coi là gặp trực tiếp. "- Toán, Lý, Hóa — 07:00–09:00" có "địa điểm" là "Lý, Hóa".
- Dán 35 buổi có phòng học thì cả 35 thẻ hiện cùng một câu.
- Sửa: địa điểm trùng tên một nơi ở thì đặt làm `place`; có "online", "meet", "zoom", "teams" thì `isOnline = true`.

### T3. Đang tìm giờ thì mất nơi ở, AI có thể bắt người dùng nhắn lại
`viewmodel/AIChatViewModel.kt:459`, `util/AIScheduleContextHelper.kt:142`, `viewmodel/SlotRequestParser.kt` (PROMPT)
- `PROMPT` vẫn bắt AI đối chiếu [NƠI Ở] và nêu nơi ở của những ngày đó khi hỏi lại. Khi không gửi, AI được dặn nhờ người dùng nhắn lại có chữ "nơi ở".
- (*) "xếp giúp mình buổi cà phê với Nam tuần này" không khớp từ nào.
- Ca: "xếp buổi họp ở quê" → "buổi chiều" → "1 tiếng" → "giờ khác đi". `takeLast(3)` đã gồm tin hiện tại (`+ promptText` chỉ lặp lại), nên chỉ nhìn được hai tin trước và "họp" rơi ra ngoài.
- Sửa: gửi tiếp khi cuộc chat còn thẻ chọn giờ chưa chốt, lấy `takeLast(4)`, thêm "cà phê", "ăn", "xếp giờ", "tìm giờ". Trong `PROMPT` thêm: không có nơi ở thì hỏi tỉnh/thành, đừng nhờ nhắn lại.

### T4. `isAt` xét tên trên mọi chặng đã ghi, bản gốc chỉ xét quanh ngày đó
`models/Stay.kt:93-98`, gọi ở `util/PlaceWarning.kt` và `util/SlotFinder.kt:156`
- (*) Chặng cũ năm 2026 tên "Đà Nẵng", chặng hiện tại tên "Da Nang", AI ghi "Đà Nẵng". App báo "Việc này ở Đà Nẵng, nhưng lúc đó bạn ở Da Nang"; `SlotFinder` loại hết giờ. Bản gốc không báo.
- Khác biệt này không nằm trong danh sách khác biệt có chủ ý. Test `marksMatter_whenBothNamesAreRecorded` đang khoá đúng hành vi này.
- Sửa: với `PlaceWarning`, truyền các chặng trong khoảng ngày trước đến ngày sau. Nếu muốn giữ thì ghi vào `DECISIONS.md`.

### T5. Giá trị AI hay viết lệch chưa được nhận
`viewmodel/AIChatViewModel.kt:783-788`
- Cùng một prompt, `find_slots_json` dùng `"offline"`, `schedule_json` dùng `"in_person"`. AI ghi `"meeting":"offline"` thì thành "không rõ", mất cảnh báo khi không có `place`.
- `"place":"Online"` hoặc `"place":"không rõ"` cho câu "Việc này ở không rõ, nhưng lúc đó bạn ở Quê".
- Sửa: nhận thêm "offline", "in-person"; coi "online", "không rõ", "unknown", "null", "n/a" là `place` trống ("online" thì đặt `isOnline = true`).

## Thấp

- **L1. `needsStays` không chuẩn hoá tên nơi** (`AIScheduleContextHelper.kt:122`). (*) Sót khi nơi ghi "TP Đà Nẵng" mà nhắn "đi Đà Nẵng", ghi "Khánh Hòa" mà nhắn "Khánh Hoà", hoặc tên lưu dạng NFD. Dùng chung `bareName`.
- **L2. `samePlace` không chuẩn hoá NFC và khoảng trắng giữa** (`Stay.kt:87`). Hai chặng liền nhau "Đà Nẵng" và "Đà  Nẵng" (hoặc NFD, từ server về) không được gộp, sinh cảnh báo "Sát lúc đổi nơi ở" giả. (*) Bản gốc không báo.
- **L3. Giờ đoán vẫn đem so.** AI thiếu giờ thì app tạm dùng 08:00, rồi có thể báo "Sát lúc bạn đổi nơi ở" theo giờ đó. Bản gốc coi là cả ngày.
- **L4. `place` dài không bị cắt** (`PlaceWarning.kt`), bản gốc cắt ở 30 ký tự.
- **L5. Danh sách dài.** Hai trường mới thêm khoảng 45 ký tự mỗi mục; trần vẫn 8192 token. Nếu JSON bị cắt, `parseAiResponse` vá lại và mất các mục cuối mà không báo (lỗi có sẵn, nay dễ gặp hơn một chút). Nên dặn bỏ hai trường này với buổi học ở trường, và báo khi phải vá.
- **L6. `isAt` chuẩn hoá lại mọi chặng cho từng khung giờ** (`SlotFinder.kt:156`), chạy trên luồng chính. Chưa đo; chỉ đáng lo khi có nhiều chặng. Tính sẵn tên một lần là đủ.

## Đã kiểm, không có vấn đề

- Regex trên ICU của Android: lookbehind một ký tự, `\p{L}`, `\p{M}`, `\Q...\E` từ `Regex.escape` đều được hỗ trợ. `\s` trên Android rộng hơn JVM (gồm NBSP), có lợi. Đây là đọc code, chưa chạy trên máy thật.
- `PlaceWarning`: biên 2 tiếng, việc cả ngày, vắt qua lúc đổi nơi, chọn lúc đổi gần nhất đều khớp bản gốc.
- `warnings`, `place`, `isOnline` không vào `textForModel`, không lưu DB, không vào log.
- `delete_json` và `find_slots_json`: cách đọc khối không đổi. `period` giữ nguyên cách tính cũ của `toEvent`.

## Test còn thiếu

- `needsStays`: "nha" với nơi "Nhà", "chuyen lich", tên có "TP", hội thoại 4 tin.
- Kiểm `requests`: sau một lượt có cảnh báo, lượt kế không chứa tên nơi ở. Test hiện tại chỉ xem `textForModel`. Thêm ca `emptyReason` (T1).
- Từ bản gốc chưa chép sang: hai chặng chồng nhau, đổi nơi lúc 00:00 (việc 01:00 và việc cả ngày), việc cả ngày vắt qua lúc đổi nơi.
- `parseAiResponse`: `"meeting":"offline"`, `"place":"Online"`. Danh sách dán có địa điểm trùng nơi ở.
- `SlotFinder`: "Quê" và "Quế" cùng có.

## Câu hỏi

1. T1: câu "không ở Đà Nẵng" có được coi là ngoại lệ không?
2. T4: muốn theo bản gốc hay giữ cách của app?

**Status:** DONE_WITH_CONCERNS
**Summary:** Luật so nơi ở đúng bản gốc ở các ca chính. Nên sửa C1 trước khi commit, rồi T1 đến T5.
**Concerns:** Chưa chạy build/test. Hành vi của AI với prompt mới (T3, L5) chỉ suy từ nội dung prompt, chưa thử với model thật.
