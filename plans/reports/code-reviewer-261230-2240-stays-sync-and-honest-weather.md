# Review: đồng bộ `stays` và thời tiết không bịa

Ngày 2026-12-30. Chỉ đọc mã, không chạy Gradle hay test. Đường dẫn rút gọn tính từ `app/src/main/java/com/example/`.

## Kết luận

Không thấy lỗi làm mất dữ liệu, lỗi migration hay sai công thức thời tiết. Nên sửa mục 1 trước khi phát hành: nó có thể làm mất chuông báo. Lỗi đã có từ trước, thay đổi này làm nó dễ xảy ra hơn.

## A. Đã xác nhận bằng cách đọc mã

### 1. High: lỗi mạng ở lượt kéo sau làm sự kiện mới không có chuông
`sync/SyncEngine.kt:57-59` (con trỏ lưu ở dòng 155)

- Tình huống: agent tạo sự kiện. App kéo `events` xong, ghi Room và lưu con trỏ. Lượt kéo `stays` ngay sau đó gặp mất mạng, 429, 5xx hoặc 400.
- `sync()` nhảy vào `catch`, bỏ qua `onDataChanged()` ở dòng 59. Lần sau server không trả lại dòng đó, `alarmsAffected` là false, nên chuông không được đặt và widget không đổi.
- Chỉ tự hết khi app khởi động lại tiến trình, khi máy khởi động lại, hoặc khi có thay đổi khác làm đặt lại chuông.
- Bản HEAD có cùng lỗi (với `pulledApplied`). Thay đổi này thêm một yêu cầu mạng sau `events`, nên lỗi riêng của `stays` nay cũng gây mất chuông.
- Huỷ giữa chừng cũng vậy: sửa nơi ở gọi `requestSync` kiểu `REPLACE` (`sync/SyncWorker.kt`), có thể huỷ lần đồng bộ sau ghi đang chạy.
- Hướng sửa: khai báo `stats` ngoài `try`; nếu `alarmsAffected` thì gọi `onDataChanged()` trong `finally` với `withContext(NonCancellable)`. Tiến trình bị giết thì `MyApplication.onCreate` đã đặt lại chuông.
- Chắc chắn: cao về luồng mã. Tần suất thực tế chưa đo.

### 2. Medium: màn hình vẫn hiện buổi đã qua khi quay lại app
`ui/components/WeatherViews.kt:56,64,115`

- Tình huống: mở app lúc 7:00, để nền, mở lại lúc 15:00 khi mất mạng. Không state nào đổi nên Compose không vẽ lại; vẫn hiện buổi Sáng và "mưa x%" tính từ 7:00. Có mạng nhưng dự báo chưa quá 60 phút cũng vậy, lệch tối đa khoảng một giờ.
- Trái với quy ước trong plan: "hôm nay chỉ tính giờ còn lại" phải đúng cả khi mất mạng nhiều giờ. Phép tính đúng, chỉ thiếu tín hiệu vẽ lại.
- Hướng sửa: giữ `now` trong state, cập nhật ở `LifecycleStartEffect` và khi sang giờ mới, rồi truyền xuống hai composable.
- Chắc chắn: khá cao, theo cách Compose hoạt động; chưa thử trên máy. Thao tác làm màn vẽ lại (đổi ngày, đổi tab) sẽ sửa được hiển thị.

### 3. Low: tắt thời tiết vẫn gửi toạ độ khi mở app (có từ trước)
`MainActivity.kt:52-58`

- Nhánh `else` chạy cả khi người dùng đã tắt thời tiết, nên mỗi lần mở app vẫn lấy vị trí và gọi Open-Meteo. `refreshWeatherIfStale` thì có kiểm tra.
- Hướng sửa: tắt thì không gọi `refreshWeather`. Chắc chắn: cao.

### 4. Low: làm tròn khác agent chính ở số đuôi .5
`models/DayWeather.kt:67-69`, `network/WeatherSyncRepository.kt:44-45`

- Python `round(26.5)` ra 26, Kotlin `roundToInt()` ra 27. Nhiệt độ có một chữ số lẻ, nên thỉnh thoảng app và agent lệch 1°C; phần trăm mây cũng vậy.
- Hướng sửa: dùng `Math.rint(x).toInt()`, hoặc chấp nhận. Chắc chắn: cao.

### 5. Low: chú thích sai về thứ tự `stays`
`sync/SyncTables.kt:30`

- Chú thích nói đặt cuối để lỗi của `stays` không chặn sự kiện. Thực tế đẩy hết rồi mới kéo: đẩy `stays` bị 400 hoặc 5xx thì không bảng nào được kéo. Hành vi này đúng doc 14 mục 5, nhưng chú thích gây hiểu nhầm. Chắc chắn: cao.

### 6. Low: vài chỗ có dự báo mà không ghi nguồn
- Widget 2x2 và 4x1 không ghi nguồn. Ở màn chính và lịch, chọn ngày ngoài 7 ngày thì các ô vẫn có biểu tượng thời tiết nhưng dòng nguồn biến mất. Cài đặt có ghi nguồn. Mã: chắc chắn; mức giấy phép đòi hỏi: chưa rõ.

### 7. Low: tài liệu chưa khớp mã
- `CODEBASE_OVERVIEW.md:55` còn ghi Room v9; `docs/architecture.md:105` dừng ở 8→9; `DECISIONS.md:118` ghi `stays` chỉ lưu trên máy; `TASK_STATE.md` còn ghi hai việc này chưa làm. Plan để bước này là "chưa làm".
- Trước khi commit: bỏ `TmpWeatherShotTest.kt` và `note.txt`.

## B. Chỉ nghi ngờ

- Low: phần trăm mưa, mây và mã trời khai kiểu `Int` (`network/WeatherApiService.kt`). Nếu Open-Meteo trả một số lẻ như `20.5`, cả lần cập nhật bị bỏ và giữ bản cũ. Chưa thấy dịch vụ trả như vậy.

## C. Phần ổn

- **Đồng bộ `stays`:** cột, định dạng giờ, thứ tự bảng, dòng bị từ chối, `stale`, xoá mềm, đếm dòng chờ, gửi lại sau quét QR đều khớp doc và `0006_stays.sql`. Con trỏ `stays` được xoá khi kết nối mới. Kéo về không kiểm tra chồng giờ.
- **Đồng hồ máy chậm:** `stampAfter` và `MAX(:now, updated_at + 1)` giữ bản sửa mới hơn bản server.
- **Chặng chồng nhau:** `mergeAdjacent` và `SlotFinder` đúng, gồm trường hợp một chặng nằm trong chặng khác.
- **Migration 9→10:** `10.json` chỉ khác `9.json` ở hai bảng thời tiết. Dự báo cũ bị xoá, bảng khác không đổi.
- **Công thức buổi:** mốc giờ, giờ còn lại của hôm nay, lớn nhất, tổng, trung bình khớp `weather.py`, trừ mục 4. Mốc 24:00 tính đúng cho ngày trước.
- **Không bịa:** lỗi hoặc trả lời rỗng thì không ghi gì; số thiếu để null; widget không còn 32°C mặc định. Bật hoặc tắt thời tiết có làm mới widget.
- **Log:** phần thời tiết không còn ghi toạ độ.

## D. Test

Đa số test mới sẽ hỏng nếu hành vi hỏng: `stays` không đụng chuông, gửi lại sau quét QR, `stale`, đồng hồ chậm, giữ dự báo khi lỗi, mốc giờ của buổi, xoá dự báo khi migration, hai chặng chồng nhau khi tìm giờ họp.

Thiếu, xếp theo mức quan trọng:
1. Kéo `events` thành công rồi `stays` lỗi: chuông vẫn phải được đặt (mục 1). Server giả hiện chỉ ép lỗi cho mọi yêu cầu, cần ép theo bảng.
2. Widget khi không có dự báo và khi tắt thời tiết. Đây là chỗ từng hiện 32°C mặc định, nay không có test.
3. `DayWeatherSection`: chưa có dự báo, đang đọc dữ liệu, dòng nguồn và giờ cập nhật.
4. `refreshWeatherIfStale`: bản mới thì không gọi, bản cũ hoặc trống thì gọi, tắt thời tiết thì không gọi.
5. Sửa chặng trong lúc đang đẩy: `markStayClean` là câu SQL riêng nên test của bảng khác không che được.
6. `cloudCover` trung bình không được kiểm tra, dù dữ liệu test có sẵn.
7. Migration: chưa kiểm tra `dirty` của `stays` còn là 1.

## Câu hỏi còn mở

- Widget có cần ghi nguồn Open-Meteo không?

**Status:** DONE_WITH_CONCERNS
**Summary:** Đồng bộ `stays`, migration và công thức thời tiết đúng đặc tả. Có 1 lỗi High (mất chuông khi lượt kéo sau bị lỗi, có từ trước nhưng nay dễ gặp hơn), 1 Medium (buổi đã qua vẫn hiện khi quay lại app), 5 Low.
**Concerns:** Chỉ đọc mã, chưa chạy test hay thử trên máy. Nên sửa mục 1 kèm test trước khi phát hành.
