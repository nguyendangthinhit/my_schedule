# My Schedule – User Workflow (mô tả DỰ ÁN CŨ, BẢN NHÁP)

Nguồn: suy ra từ code và ghi chú cũ (`docs/archive/project-state-old.md`, `docs/archive/TEMP_AI_FIX_NOTES.md`). **Chưa phỏng vấn user**, nên từng luồng chờ user xác nhận. Luồng → chức năng → dữ liệu đối chiếu `docs/architecture.md`.

## Vai trò
| Vai trò | Mô tả |
|---|---|
| Người dùng | Chủ thiết bị, không đăng nhập, toàn quyền trên dữ liệu của mình |
| Agent ngoài / web | Chưa có ở dự án cũ (thuộc dự án mới) |

## Luồng 1. Thêm sự kiện thủ công
- Bắt đầu: nút thêm (+) ở app, hoặc dấu (+) trên widget (mở route `add_event`).
- Bước: nhập tiêu đề, danh mục, ngày, giờ bắt đầu/kết thúc hoặc cả ngày, lặp (NONE/DAILY/WEEKLY/MONTHLY), (tùy chọn, mặc định tắt) bật nhắc trước N phút, (tùy chọn) bật "Sự kiện quan trọng" (chỉ hiện khi bật nhắc; Android 14+ chưa cấp quyền toàn màn hình thì app mở màn Cài đặt để cấp) → Lưu.
- Kết quả: `EventRepository.insertEvent` ghi `events` + `reminders` (`dirty = true`); đặt chuông AlarmManager; widget cập nhật.
- Lỗi/ngoại lệ: thiếu tiêu đề; chưa cấp quyền thông báo/báo thức chính xác thì chuông không kêu (chi tiết xử lý: chưa có thông tin).

## Luồng 2. Xem và hoàn thành việc trong ngày
- Bắt đầu: tab "Việc cần làm".
- Bước: chọn ngày ở thanh tuần → xem danh sách theo giờ → chạm để đánh dấu xong/chưa xong; tìm theo từ khóa, lọc danh mục.
- Kết quả: `toggleCompletion`/`setCompletion` ghi `event_completions` theo từng ngày (sự kiện lặp hoàn thành riêng từng ngày); thanh tiến độ cập nhật.

## Luồng 3. Xem lịch (ngày/tuần/tháng/năm)
- Bắt đầu: tab "Lịch trình" → chọn chế độ.
- Kết quả: hiển thị sự kiện, lịch âm, ngày lễ, thời tiết nếu bật. Chỉ đọc.
- Thời tiết: nhiệt độ, khả năng mưa, giờ cập nhật, nguồn Open-Meteo.com; chạm để xem Sáng/Trưa/Chiều/Tối (hôm nay chỉ tính giờ còn lại). Mất mạng: giữ bản cũ kèm giờ cập nhật; chưa có bản nào: "Chưa có dự báo thời tiết". Quay lại app khi dự báo quá 1 giờ thì tự lấy lại.
- Widget vuông và ngang: nhiệt độ và khả năng mưa của phần còn lại hôm nay. App đóng vẫn tự lấy dự báo mới khoảng 1 giờ một lần, máy ngủ lâu thì trễ hơn (`network/WeatherRefresh.kt`, chạy cùng `SyncWorker`), theo vị trí lần mở app gần nhất.
- Hỏi trong chat AI ("mai có mưa không", "3 ngày tới ngày nào đi chơi được"): AI trả lời theo đúng dự báo đang hiện trên lịch. Chỉ có 7 ngày, ở nơi của máy; hỏi nơi khác hoặc tin bão thì AI nói chưa có (`util/AiWeatherContext.kt`).

## Luồng 3b. Nơi ở trên lịch
- Bắt đầu: tab "Lịch trình", bấm dòng có biểu tượng ghim dưới thanh chọn ngày.
- Bước: nhập nơi (hoặc bấm nơi đã có), từ ngày/giờ, đến ngày/giờ, màu. Không chọn giờ thì tính từ đầu ngày / đến hết ngày. Cùng nơi thì cùng màu.
- Kết quả: lịch tháng tô nền ô ngày (trái là 0 giờ, phải là 24 giờ), lịch tuần và ngày tô theo trục giờ; phần thông tin ngày ghi ví dụ "Quê đến 09:00 → Đà Nẵng từ 09:00".
- Lỗi/ngoại lệ: hai chặng chồng giờ thì không lưu, báo tên chặng bị trùng. Xoá chặng không đụng tới sự kiện.
- Đồng bộ với agent lịch như sự kiện; không đặt lại chuông hay làm mới widget. Chỉ gửi nơi ở cho AI khi một trong các tin gần đây của người dùng nói tới gặp gỡ, nơi chốn hoặc tên nơi đã ghi (`AIScheduleContextHelper.needsStays`).

## Luồng 4. AI lên lịch hàng loạt (dán danh sách)
- Bắt đầu: tab "Trợ lý AI", dán danh sách buổi học/việc.
- Bước: app gửi AI → AI trả khối `schedule_json` → app hiển thị thẻ chọn từng buổi → người dùng tích chọn → bấm "AI thêm vào lịch trình". Mỗi thẻ có thể kèm cảnh báo vàng (⚠): AI thiếu/sai ngày-giờ-tên phải đoán, đụng giờ lịch có sẵn, trùng hệt lịch có sẵn hoặc trùng trong cùng lô (hai loại trùng bị bỏ tick sẵn). Khi AI lỗi, nếu câu có từ như "lịch"/"việc" thì chỉ hiện lịch mẫu do app tạo (có nhãn, không tick sẵn); khi AI đã trả lời thì app không tự bịa lịch mẫu.
- Cảnh báo sai nơi (`util/PlaceWarning.kt`, cùng luật với D-42 của agent chính; chỉ báo, không bỏ tick, không gửi cho AI): việc ở nơi khác nơi ở lúc đó; cách lúc đổi nơi ở dưới 2 tiếng; biết nơi mà chưa ghi nơi ở lúc đó; phải tới tận nơi mà không rõ ở đâu thì nhắc xem lại địa điểm. Ghi chú đúng bằng tên nơi đã ghi thì coi là nơi diễn ra. Không báo khi họp online, khi AI không nêu nơi lẫn kiểu gặp, hoặc khi chưa ghi nơi ở nào.
- Kết quả: sự kiện được ghi qua Repository. AI chỉ đặt `important: true` khi người dùng nói rõ sự kiện quan trọng; thẻ chọn lịch chưa có nút bật/tắt cờ này (sửa lại ở màn sự kiện). Mỗi mục trên thẻ có nút chuông, mặc định tắt (Luồng 7).
- Lỗi/ngoại lệ (đã code): key bị 429/5xx → xoay key; Gemini lỗi → thử chuỗi model dự phòng rồi sang Groq (và ngược lại); AI lỗi hẳn mà tin nhắn đúng định dạng `Thứ 2 (02/11) - Môn, phòng — 09:15–11:15` → `parsePastedSchedule` đọc cục bộ; vẫn lỗi → hiện lỗi gốc của nhà cung cấp.

## Luồng 4c. AI gợi ý giờ họp
- Bắt đầu: tab "Trợ lý AI", nhắn ví dụ "xếp trong tuần này 1 buổi họp với Bạn về dự án", chưa nêu giờ cụ thể.
- Bước: AI hỏi gộp những phần còn thiếu (online/offline, ở đâu, buổi nào, bao lâu) → AI gửi khối `find_slots_json` (chỉ có điều kiện, không có giờ) → app tự tính giờ trống từ lịch thật và nơi ở → thẻ khoảng 3 giờ kèm lý do, chọn MỘT → bấm "Thêm ...".
- Luật tính giờ: 8h-22h trừ khi người dùng nêu khung khác; cách hiện tại ít nhất 1 tiếng; tìm tối đa 31 ngày; ngày lễ không tính là bận; sự kiện không ghi giờ (ví dụ hạn nộp bài) chỉ hiện cảnh báo, không chặn cả ngày. Họp offline: không xếp lúc đang ở nơi khác, cách lúc đổi nơi ở 2 tiếng; ngày chưa ghi nơi ở thì xếp sau và có cảnh báo. Họp online gần lúc di chuyển thì có cảnh báo.
- Muốn giờ khác: nhắn tiếp "giờ khác", AI gửi lại điều kiện và bỏ các giờ đã gợi ý. Thẻ cũ của cùng buổi (cùng tên) bị khoá để không thêm hai lần.
- Dời lịch mà chưa nêu giờ mới: thẻ xác nhận xoá lịch cũ đi cùng thẻ chọn giờ mới, không gợi ý lại giờ cũ.
- Lỗi/ngoại lệ: không còn giờ phù hợp → nói lý do. Lúc bấm thêm, giờ đã qua hoặc vừa có lịch khác → không thêm, báo trên thẻ. Mở lại cuộc chat cũ thì thẻ không còn, chỉ còn danh sách giờ dạng chữ.

## Luồng 5. AI xóa/sửa lịch
- Bắt đầu: nhắn "xóa lịch đánh cầu" ở tab Trợ lý AI.
- Bước: AI nhận danh sách lịch có mã E1, E2... → đề xuất khối `delete_json` → app hiện thẻ xác nhận "Xóa N lịch" / "Hủy".
- Kết quả: chỉ khi bấm Xóa mới gọi `deleteEvents` (xóa mềm). Hủy thì không đổi gì. Sửa = `delete_json` + `schedule_json` trong cùng câu trả lời.
- Ngoại lệ: câu mơ hồ → AI phải hỏi lại. **Chưa test thực tế trên máy** (kịch bản: `docs/testing-acceptance.md` mục 5-9).
- Tiện ích: nút copy dưới mỗi tin nhắn trong chat, cả của người dùng lẫn AI (`ui/screens/AIScreen.kt`).

## Luồng 4b. Sự kiện từ nguồn ngoài (Gmail, Slack...)
- App không đọc Gmail. Calendar_Asisstant (repo `Agent`, đang hoãn) đọc nguồn, ghi vào agent lịch; app kéo về khi đồng bộ.
- Danh sách sự kiện ở Home hiện "Từ Gmail"... khi `source` khác `app`. Người dùng sửa/xoá như sự kiện thường; khi sửa, app giữ nguyên `source`, `external_id`, địa điểm, ghi chú chuông.

## Luồng 5b. Lịch sử chat AI
- Mở tab Trợ lý AI: mở lại cuộc chat gần nhất. Nút lịch sử (góc trên) mở danh sách cuộc chat: mở lại, xoá (có hỏi lại), "Cuộc chat mới". Đang chờ AI trả lời thì không đổi cuộc chat được.
- Lưu trong Room trên máy, không đồng bộ. Chỉ lưu chữ: mở lại cuộc chat cũ thì thẻ thêm/xoá lịch không còn bấm được. Tin báo lỗi và câu dự phòng khi AI lỗi không lưu.
- Gửi kèm cho model: các tin gần nhất trong khoảng 8 000 ký tự (`viewmodel/ChatContextWindow.kt`); tin cũ hơn AI không thấy.

## Luồng 6. Hỏi đáp về lịch
- Bắt đầu: hỏi ở tab Trợ lý AI ("tuần này còn việc gì chưa xong?").
- Kết quả: `AIScheduleContextHelper` đưa dữ liệu Room vào prompt; `answerDirectLocally` trả lời trực tiếp từ dữ liệu cục bộ, dùng được khi mất mạng.

## Luồng 7. Nhắc việc
- **Chuông là tuỳ chọn, mặc định tắt** khi thêm sự kiện ở mọi chỗ: thêm tay, thẻ AI đề xuất (nút chuông ở từng mục), thẻ chọn giờ họp (ô "Nhắc trước 15 phút"), Study Planner, Weekly Review, sự kiện agent gửi về. Chuông chỉ tự bật khi người dùng nhờ AI nhắc (`remind: true`), khi sự kiện được đánh dấu quan trọng, hoặc khi sự kiện kéo về có mốc nhắc trên server. Muốn nhắc thêm việc nào thì mở việc đó và bật. Sự kiện có từ trước 2027-01-01 giữ nguyên chuông đang bật.
- Nhờ AI dời hoặc sửa lịch thì lịch mới giữ chuông, mốc nhắc và cờ quan trọng của lịch cũ (`AiProposalChecker.carryReminders`; ghép theo tên, hoặc khi chỉ có một cái xoá và một cái thêm). Tắt chuông ở máy này thì máy khác cũng tắt sau khi đồng bộ, trừ sự kiện quan trọng.
- Bắt đầu: đến mốc `start - remind_before_minutes`.
- Kết quả: `NotificationReceiver` hiện thông báo (và chuông nếu bật trong Cài đặt). Có nút "thử thông báo" trong Cài đặt.
- **Sự kiện quan trọng** (`is_important`): dùng kênh riêng, luôn kêu và rung kể cả khi tắt chuông trong Cài đặt; hiện thông báo nổi (heads-up); khi máy khóa/tắt màn hình thì bật sáng màn hình `ImportantEventActivity` (tiêu đề, giờ, ghi chú; nút "Đã xem", "Hoàn thành", "Mở ứng dụng"). Khi đang dùng máy, Android chỉ hiện banner nổi. Vẫn tôn trọng công tắc tổng "bật thông báo".
- Sau khi khởi động lại máy hoặc cập nhật app: Android xóa mọi báo thức của app; `BootReceiver` tự đặt lại toàn bộ chuông từ Room (không cần mở app). Trên Redmi/HyperOS phải bật "Tự khởi động" cho app, xem `docs/deployment.md` mục 2b.
- Ngoại lệ: tắt thông báo/chuông trong Cài đặt; HyperOS/MIUI chặn nền nếu chưa cấu hình mục 2b.

## Luồng 7b. Tự đồng bộ
- Thêm, sửa, xoá, tick xong trong app: tự gửi lên agent lịch sau khoảng 2 giây; mất mạng thì gửi khi có mạng lại.
- Thay đổi từ agent hoặc máy khác: app đang mở thì tự hiện trong khoảng 15 giây (`sync/LiveSync.kt`); mở app hoặc quay lại app thì kéo về ngay; app đóng thì khoảng 15 phút, widget cũng theo nhịp này.
- App đóng và máy nằm yên: `sync/SyncAlarmReceiver.kt` dùng báo thức đánh thức app 15 phút một lần để kéo lịch về rồi đặt chuông trên máy, nên không cần mở app. Chuông đã đặt thì kêu cả khi mất mạng. Cần để pin của app ở "Không hạn chế" (`docs/deployment.md` mục 2b), không thì Android có thể chặn mạng lúc máy ngủ.
- Sự kiện mới về máy khi mốc nhắc đã lỡ mà chưa tới giờ: báo ngay một lần. Máy tắt nguồn hoặc mất mạng suốt tới giờ sự kiện thì không báo được.
- Nút "Đồng bộ ngay" trong Cài đặt chỉ còn để kiểm tra.
- Đang sửa một sự kiện mà có thay đổi đồng bộ về: các ô đang mở không đổi; bấm lưu thì chỉ ghi những ô người dùng đã sửa (`mergeUserEdits`). Sự kiện vừa bị xoá ở nơi khác thì báo, không tự thêm lại.

## Luồng 8. Cài đặt
Quản lý danh mục (thêm/xóa, 18 màu), nhập danh sách API key Gemini/Groq, chọn nhà cung cấp và model, bật/tắt thông báo, chuông, lịch âm, thời tiết GPS, giao diện sáng/tối/hệ thống.

## Luồng 9. Widget
Widget 2x2, 4x2, 2x1: bấm (+) mở thêm sự kiện; bấm nền mở tab Việc cần làm.

## Liên kết luồng → chức năng
| Luồng | Code chính |
|---|---|
| 1, 2 | `ui/screens`, `EventViewModel`, `ScheduleViewModel`, `EventRepository` |
| 3b | `StayViewModel`, `StayRepository`, `models/Stay.kt`, `ui/components/Stay*.kt` |
| 4c | `SlotRequestParser`, `util/SlotFinder.kt`, `models/MeetingSlot.kt`, `ui/components/SlotChoiceCard.kt` |
| 4, 5, 6 | `AIChatViewModel`, `AiProposalChecker`, `util/PlaceWarning.kt`, `AIScheduleContextHelper`, `AiConfigHelper`, `Gemini/GroqApiService` |
| 7 | `NotificationHelper`, `NotificationReceiver` |
| 9 | `widget/*` |

## Chưa có thông tin (cần user)
Tên màn hình/nút chính xác, lỗi thường gặp trong thực tế, luồng Study Planner và Weekly Review, luồng onboarding (`welcome` có dùng không: `startDestination = "main"`).
