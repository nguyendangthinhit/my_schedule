# PROJECT_STATE

> Ảnh chụp "dự án đang ở đâu". Tiến độ task: `TASK_STATE.md`. Cấu trúc code: `CODEBASE_OVERVIEW.md`. Lý do quyết định: `DECISIONS.md`. Vấn đề tồn tại: `ISSUES.md`.

_Cập nhật: 2027-01-02_

Mô hình hiện tại: app Android một người dùng/thiết bị, dữ liệu trong Room, gọi AI/thời tiết trực tiếp từ app.
Hướng đã chốt (2026-11-20, `AGENTS.md` mục 1b): app là **thành phần con phía thiết bị của hệ thống Agent** (repo chính ở `D:\py\git\Agent`). Lịch do agent chính ghi qua MCP vào agent lịch (Supabase); app kéo về Room và đẩy thay đổi của người dùng lên qua API đồng bộ của agent lịch. App không nối thẳng Supabase, không mở cổng. Phần này theo `docs/agent-chinh/` là chuẩn. Từ 2026-12-12 (D-25/D-26 ở repo `Agent`): agent chính bỏ Zalo, kênh từ xa là app agent Android riêng qua relay Cloudflare; không ảnh hưởng đồng bộ lịch của app này ([DECISIONS](DECISIONS.md)).

## 1. Dự án
- My Schedule: quản lý lịch cá nhân + trợ lý AI + widget. Chưa phát hành (`versionCode 1`).
- Giai đoạn: viết lại app theo vai trò agent con. Room v7 theo doc 13 xong; code đồng bộ phía app xong (có màn quét QR; đồng bộ lịch đã chạy thật trên Samsung từ 2026-12-28, theo ghi chép ở repo `Agent`).
- Môi trường chạy: emulator `emulator-5554`, điện thoại thật `RF8R6009JNY` qua adb (đã cài và chạy bản mới nhất 2026-11-20; cách làm: `docs/deployment.md` mục 2).

## 2. Hạ tầng và tích hợp
| Thành phần | Trạng thái |
|---|---|
| Room | v11, migration 2→…→6 tay, 6→7 tới 10→11 AutoMigration; test migration 3→4 tới 10→11; không còn destructive migration |
| Gemini / Groq | Tích hợp, failover và xoay key có code; Groq mặc định `gpt-oss-120b` |
| Open-Meteo, Nager.Date | Tích hợp có code, chưa xác minh chạy thực tế gần đây |
| Agent lịch (API đồng bộ, doc 14) | Code app xong (`sync/` + màn quét QR trong Cài đặt), agent lịch đã deploy, Samsung đồng bộ lịch đạt 2026-12-28 (ghi chép ở repo `Agent`). Bảng `stays`: server nhận từ 2026-12-30, chưa thử với app thật |
| CI | Không có |
| Test tự động | Chạy 2027-01-02: 327 test trong mã nguồn, 0 lỗi (gồm migration 6→7, engine đồng bộ, kết nối QR, múi giờ VN, vị trí thời tiết) |

## 3. Tính năng
- ✅ Hoạt động, user test tay đạt 2026-11-21 (máy thật `RF8R6009JNY`, kết quả do user báo): Room v6 (lịch cũ còn nguyên, thêm/sửa/xóa đúng), hàng rào AI (cảnh báo trùng/đụng giờ, mã xóa không khớp, lịch mẫu có nhãn; `docs/testing-acceptance.md` mục 8b), sự kiện quan trọng nổi toàn màn hình (mục 13).
- Các tính năng khác: chưa có bằng chứng test tay ghi nhận trong repo (xem nhóm 🧪 và ⏳ bên dưới).
- ⏳ Code xong, chờ test tay (theo ghi chú ngày 2026-11-05): xóa lịch bằng AI có thẻ xác nhận, nút copy tin nhắn user, dán danh sách 35 buổi, failover Groq/Gemini, tự đổi model/provider khi chạm giới hạn (commit `4bc2bc2`).
- ✅ Study Planner, Weekly Review báo lý do khi AI lỗi (agent thử trên Samsung khi mất mạng, 2026-12-26). 🧪 Study Planner do AI lập: chưa kiểm tra lại sau khi đổi model.
- ✅ Mã hoá key AI bằng Keystore (agent kiểm trên Samsung, 2026-12-26); chưa thử Redmi.
- 🧪 Có trong code, chưa test tay (theo ghi chú): Việc cần làm, lịch 4 chế độ, lịch âm, thống kê, widget, nhắc việc, quản lý danh mục, theme (`project_state.md` §2 mô tả, chưa xác minh).
- ✅ Room v7, v8: migration trên dữ liệu thật máy Samsung giữ đủ (2026-12-11, agent kiểm bằng sqlite).
- ✅ Lịch sử chat AI nhiều cuộc chat (lưu Room, mở lại, xoá): user test tay trên Samsung đạt 2026-12-12.
- ✅ Đồng bộ lịch với agent lịch (kéo/đẩy, xoá mềm), kết nối bằng quét QR: đạt trên Samsung 2026-12-28 (ghi chép ở repo `Agent`). Chưa thử: báo token sai, hiện dòng bị từ chối, cài lại app.
- 🧪 Chuông nhắc là tuỳ chọn, mặc định tắt; app đang mở thì tự đồng bộ 15 giây một lần: code xong 2027-01-01, chưa cài lên máy, chưa chạy với agent lịch thật. App đóng thì báo thức kéo lịch 15 phút một lần. Agent chính gửi được mốc nhắc từ 2027-01-01 (D-44, đã deploy theo ghi chép ở repo `Agent`), chưa nghiệm thu chung.
- 🧪 AI trong app báo lịch ở sai nơi, chỉ gửi nơi ở cho AI khi cần: code xong 2027-01-01, test với AI giả; chưa thử AI thật, chưa cài lên máy.
- 🧪 Nơi ở trên lịch (tô màu theo chặng, Room v9): code xong 2026-12-30, có test và ảnh chụp Robolectric; chưa cài lên máy. Đồng bộ `stays` code xong cùng ngày, test với server giả, chưa chạy với agent lịch thật.
- 🧪 Thời tiết không bịa số, khả năng mưa theo buổi (Room v10): code xong 2026-12-30, chưa cài lên máy. Widget có khả năng mưa và tự cập nhật khi app đóng, chat AI trả lời được thời tiết: code xong 2027-01-01, chưa thử AI thật.
- 🧪 Ghi chú (Room v11, màn riêng, đồng bộ hai chiều, D-45): code xong 2027-01-02, test với server giả. Chưa cài lên máy, chưa chạy với server thật. Server có bảng `notes` từ 2027-01-02 (theo doc ghi chú mục 7).
- 🧪 Nút AI trong ghi chú (tổng hợp, viết lại tại chỗ): code xong 2027-01-02, test với AI giả; chưa thử AI thật, chưa cài lên máy.
- 🧪 AI gợi ý khoảng 3 giờ họp, chọn một (tính theo lịch và nơi ở): code xong 2026-12-30, test với AI giả; chưa thử AI thật, chưa cài lên máy.
- 🔲 Chưa có: chính sách quyền riêng tư.
- ⛔ Không làm: chưa có quyết định "không làm" nào được ghi.

## 4. Ràng buộc và việc cần khi lên production
- Chưa có quy trình release (xem `docs/deployment.md` §4-5): keystore, minify, (destructive migration đã bỏ 2026-11-21).

## 5. Blocker / rủi ro lớn
- Chưa test thực tế các thay đổi AI trên máy thật: cần cắm điện thoại hoặc dùng emulator.
- Danh sách model AI có thể lỗi thời bất cứ lúc nào (đã xảy ra ở `2b483c9`).
- `docs/archive/project-state-old.md` lỗi thời (Room v3, Llama/Mixtral); không dùng làm nguồn kỹ thuật.
