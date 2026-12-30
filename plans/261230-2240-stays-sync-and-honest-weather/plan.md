# Đồng bộ nơi ở và thời tiết không bịa

User giao 2026-12-30. Nguồn: `D:\py\git\Agent\docs\handover-to-my-schedule-weather-and-stays.md`.

| # | Việc | Trạng thái |
|---|---|---|
| 1 | Chép doc mới từ repo `Agent` sang `docs/agent-chinh/` | xong |
| 2 | `stays` vào `sync/`: đẩy, kéo, con trỏ, đếm dòng chờ, gửi lại khi quét QR; ghi nơi ở thì hẹn đồng bộ | xong |
| 3 | Bỏ dự báo bịa (app và widget); lỗi mạng thì giữ bản cũ, chưa có thì ghi "chưa có dự báo" | xong |
| 4 | Khả năng mưa theo buổi, tính như `agent-core/agent_core/weather.py`; Room v10 | xong |
| 5 | Ghi nguồn Open-Meteo, giờ cập nhật; không log toạ độ | xong |
| 6 | Test, lint, review, tài liệu | xong |

Quy ước:
- `stays` đổi thì không đặt lại chuông, không làm mới widget (doc 14 mục 4.3).
- Kéo về có thể có hai chặng chồng nhau: vẫn hiện cả hai; gợi ý giờ họp coi như không ở nơi đó.
- Lưu số liệu theo giờ, tính buổi lúc hiện, để "hôm nay chỉ tính giờ còn lại" vẫn đúng khi mất mạng nhiều giờ.
- Bảng thời tiết là cache: migration v9→v10 xoá sạch để bỏ dự báo bịa đã lưu.

Không làm: dự báo theo nơi ở (bàn giao mục 3.4, chờ user); cảnh báo sai nơi, gửi nơi ở cho AI khi cần (user đang chia việc cho Claude khác).
