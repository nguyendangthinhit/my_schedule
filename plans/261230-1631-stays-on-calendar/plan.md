# Nơi ở trên lịch (bước 1) và gợi ý lịch họp (bước 2)

User duyệt 2026-12-30. Bước 1 làm trước; bước 2 cần dữ liệu của bước 1.

## Bước 1: nơi ở trên lịch
| # | Việc | Trạng thái |
|---|---|---|
| 1 | Room v9: bảng `stays` (AutoMigration 8→9), DAO, repository | xong 2026-12-30 |
| 2 | `models/Stay.kt`: cắt chặng theo ngày, tìm chặng chồng nhau, câu mô tả | xong 2026-12-30 |
| 3 | Bảng trượt thêm/sửa/xoá chặng | xong 2026-12-30 |
| 4 | Tô màu lịch tháng (trái sang phải theo giờ), tuần/ngày (theo trục giờ), dòng chú thích | xong 2026-12-30 |
| 5 | Test migration, repository, logic chặng; lint | xong 2026-12-30 (chưa cài lên máy) |

Quy ước:
- `start_at`, `end_at`: chữ `yyyy-MM-ddTHH:mm`, giờ Việt Nam. `end_at` không tính vào chặng; "hết 3/1" lưu là `2027-01-04T00:00`.
- Hai chặng không được chồng nhau: báo tên chặng bị trùng, không tự cắt.
- Cùng tên nơi thì cùng màu.
- Có sẵn cột chung (`updated_at`, `deleted_at`, `dirty`, xoá mềm) vì user muốn đồng bộ sau. Chưa thêm vào `sync/`: server chưa có bảng.

## Bước 2: gợi ý lịch họp (user cho làm 2026-12-30)
| # | Việc | Trạng thái |
|---|---|---|
| 1 | `util/AiDateParser.kt`: ngày không có năm lấy năm hợp lý ("3/1" gõ cuối tháng 12 là năm sau) | xong 2026-12-30 |
| 2 | `util/SlotFinder.kt`, `models/MeetingSlot.kt`: tính giờ trống, chọn khoảng 3 lựa chọn | xong 2026-12-30 |
| 3 | `viewmodel/SlotRequestParser.kt`: khối `find_slots_json` và luật cho AI | xong 2026-12-30 |
| 4 | Nơi ở và số ngày còn lại của tuần vào ngữ cảnh AI | xong 2026-12-30 |
| 5 | `ui/components/SlotChoiceCard.kt`: thẻ chọn MỘT giờ | xong 2026-12-30 |
| 6 | Test, lint, review, tài liệu | xong 2026-12-30 |

Quy ước:
- AI chỉ hỏi phần còn thiếu, gộp một tin: online/offline, họp ở đâu, buổi nào, bao lâu. Đủ thì gửi `find_slots_json`; app tính giờ, AI không tự nêu giờ.
- Giờ 8h-22h (người dùng nêu khung khác thì theo khung đó), cách hiện tại ít nhất 1 tiếng, tìm tối đa 31 ngày. Ngày lễ không tính là bận. Sự kiện không ghi giờ chỉ cảnh báo, không chặn cả ngày.
- Offline: không nằm trong chặng ở nơi khác, cách mọi lúc đổi nơi ở 2 tiếng. Ngày chưa ghi nơi ở thì vẫn gợi ý nhưng xếp sau và có cảnh báo. Online gần lúc di chuyển: xếp sau, có cảnh báo.
- Lúc bấm thêm, app kiểm tra lại: giờ đã qua hoặc vừa có lịch khác thì không thêm. Có thẻ mới cho cùng buổi thì khoá thẻ cũ.

## Sau đó
- (Xong phía app 2026-12-30, xem `plans/261230-2240-stays-sync-and-honest-weather/plan.md`) Đồng bộ `stays`: sửa doc 13, doc 14, SQL và server ở repo `Agent`, copy doc về đây, rồi thêm vào `sync/`.
