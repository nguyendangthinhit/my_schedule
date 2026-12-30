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

## Bước 2: gợi ý lịch họp (chưa làm)
- AI chỉ hỏi thông tin còn thiếu, gộp một tin: online/offline, họp ở đâu, buổi nào, bao lâu.
- App tự tính giờ trống từ lịch thật (8h-22h); họp offline chỉ lấy lúc ở đúng nơi, chừa 2 tiếng trước và sau lúc đổi nơi ở.
- Thẻ khoảng 3 lựa chọn kèm lý do, chọn một.
- Đưa nơi ở vào ngữ cảnh AI. Sửa lỗi năm: "3/1" gõ cuối tháng 12 phải ra năm sau.

## Sau đó
- Đồng bộ `stays`: sửa doc 13, doc 14, SQL và server ở repo `Agent`, copy doc về đây, rồi thêm vào `sync/`.
