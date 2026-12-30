# My Schedule

App Android quản lý lịch cá nhân: việc cần làm, lịch ngày/tuần/tháng/năm, lịch âm Việt Nam, thời tiết theo vị trí, widget, chuông nhắc, và trợ lý AI (Gemini/Groq) để hỏi đáp và thêm/xoá lịch.

App đang được viết lại thành **thành phần phía thiết bị của hệ thống Agent**: lịch do agent chính ghi vào agent lịch, app kéo về Room và đẩy thay đổi của người dùng lên. App không nối thẳng Supabase. Xem `AGENTS.md` mục 1b và `docs/agent-chinh/`.

## Tính năng chính
- Lịch 4 chế độ, lịch âm, ngày lễ, danh mục màu, sự kiện quan trọng (thông báo toàn màn hình).
- Chuông nhắc theo giờ Việt Nam (cả app chạy theo giờ VN, kể cả khi máy đặt múi giờ khác); tự đặt lại sau khi khởi động lại máy.
- Thời tiết 7 ngày, khả năng mưa theo buổi (Open-Meteo.com) theo vị trí máy, không cần Google Play Services.
- Trợ lý AI: hỏi về lịch, dán danh sách để thêm hàng loạt, đề xuất xoá có thẻ xác nhận; lịch sử nhiều cuộc chat lưu trên máy.
- Đồng bộ với agent lịch (kéo/đẩy, xoá mềm), kết nối bằng quét QR. Chờ server agent lịch để chạy thật.
- Widget màn hình chính (3 cỡ).

## Công nghệ
Kotlin, Jetpack Compose, Room (v8), WorkManager, Retrofit/Moshi/OkHttp, ZXing. `minSdk 28`, `targetSdk 36`.

## Build và cài
Dự án không có `gradlew`; dùng Gradle 9.3.1 đã cache và JDK của Android Studio:

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
GRADLE=~/.gradle/wrapper/dists/gradle-9.3.1-bin/23ovyewtku6u96viwx3xl3oks/gradle-9.3.1/bin/gradle
$GRADLE :app:testDebugUnitTest --offline   # unit test
$GRADLE assembleDebug --offline            # APK: app/build/outputs/apk/debug/app-debug.apk
$GRADLE installDebug --offline             # cài lên máy đang cắm adb
```

Hoặc mở thư mục này bằng Android Studio và chạy cấu hình `app`.

**API key AI:** nhập trong app (biểu tượng 🔑 ở tab Trợ lý AI). Có thể đặt sẵn khi build bằng file `.env` ở thư mục gốc theo mẫu `.env.example` (`GEMINI_API_KEY`, `GROQ_API_KEY`). Không commit `.env`.

**Máy Xiaomi/Redmi (HyperOS/MIUI):** phải bật "Tự khởi động", tắt tiết kiệm pin cho app... để chuông chạy. Xem `docs/deployment.md` mục 2b.

## Tài liệu
| Nội dung | File |
|---|---|
| Bản đồ tài liệu | `docs/doc-map.md` |
| Kiến trúc, database | `docs/architecture.md` |
| Luồng người dùng | `docs/user-workflow.md` |
| Tích hợp (AI, thời tiết, ngày lễ) | `docs/integration-contract.md` |
| Build, cài, cấu hình máy | `docs/deployment.md` |
| Test và nghiệm thu | `docs/testing-acceptance.md` |
| Đặc tả hệ thống Agent (chuẩn cho phần đồng bộ) | `docs/agent-chinh/` |
| Cách agent làm việc trong repo | `AGENTS.md` |
