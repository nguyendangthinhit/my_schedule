# My Schedule – Triển khai và hạ tầng (mô tả DỰ ÁN CŨ, BẢN NHÁP)

## 1. Môi trường
| Môi trường | Hiện trạng |
|---|---|
| Dev | Android Studio + Gradle 9.3.1 (không có `gradlew`), JDK của Android Studio (`.../Android Studio/jbr`) |
| Test | Emulator `emulator-5554` hoặc điện thoại Samsung SM-A325F (Android 13) qua adb |
| Máy dùng thật (đích) | **Redmi K60 Ultra, ROM nội địa Trung Quốc** (HyperOS/MIUI, không có Google Play Services). Chưa có cách test trực tiếp từ máy dev; xem mục 2b |
| Production | Chưa có (chưa lên Google Play; `versionCode = 1`, `versionName = "1.0"`) |
Không có hạ tầng server.

## 2. Build và cài
```
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
~/.gradle/wrapper/dists/gradle-9.3.1-bin/23ovyewtku6u96viwx3xl3oks/gradle-9.3.1/bin/gradle installDebug --offline
adb devices                                   # phải thấy trạng thái "device"
adb shell am start -n com.aistudio.myschedule.xcvtq/com.example.MainActivity
adb logcat -s AIChat:*                        # đọc log AI; thêm -d để xem log đã có rồi thoát
adb exec-out screencap -p > screen.png        # chụp màn hình thiết bị
```
- adb: `C:\Users\ADMIN\AppData\Local\Android\Sdk\platform-tools\adb.exe` (v1.0.41). Có nhiều thiết bị thì thêm `-s <serial>` (ví dụ `-s emulator-5554`).
- `installDebug` cài đè, giữ dữ liệu. Chữ ký khác (APK cũ) → `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, phải gỡ và mất dữ liệu app.
- Chuẩn bị điện thoại (làm một lần):
  1. Bật Tùy chọn nhà phát triển: Cài đặt → Thông tin điện thoại → bấm 7 lần vào "Số bản dựng".
  2. Bật **USB debugging** trong Tùy chọn nhà phát triển.
  3. Cắm cáp (phải là cáp dữ liệu, không chỉ sạc), chọn "Luôn cho phép" ở hộp thoại gỡ lỗi USB. Máy chỉ sạc thì chọn "Truyền tệp (MTP)" ở thông báo USB.
  4. Xiaomi/Oppo/Vivo/Realme: bật thêm **"Cài đặt qua USB"**, nếu không `adb install` bị chặn.
  5. `adb devices` hiện `unauthorized` thì bấm cho phép lại trên máy; không nhận máy thì thử cáp/cổng khác.
- Mặc định dùng cáp; Android 11+ có thể dùng `adb pair` qua Wi-Fi nếu muốn không dây.
- Gỡ app cũ (khi lỗi chữ ký) sẽ mất dữ liệu trong app: báo trước khi làm.
- Ký debug: dùng `debug.keystore` ở thư mục gốc nếu có, không có thì bỏ qua (`app/build.gradle.kts`, commit `ff0677e`).

## 2b. Cấu hình bắt buộc trên Redmi K60 Ultra (HyperOS/MIUI nội địa)
Android tiêu chuẩn đã đủ để chuông chạy, nhưng HyperOS/MIUI tự chặn app chạy nền. Nếu không bật các mục dưới, chuông nhắc và việc đặt lại chuông sau khi khởi động lại máy (`util/BootReceiver.kt`) có thể không chạy dù code đúng. App không tự bật được các mục này; người dùng phải làm tay (tên menu có thể khác nhẹ theo bản HyperOS):
1. **Tự khởi động**: Cài đặt → Ứng dụng → Quản lý ứng dụng → My Schedule → Tự khởi động → Bật. (Thiếu mục này thì sau khi khởi động lại máy, receiver `BOOT_COMPLETED` không được gọi.)
2. **Tiết kiệm pin**: cùng trang ứng dụng → Tiết kiệm pin → "Không hạn chế".
3. **Thông báo**: bật; mở kênh "sự kiện quan trọng" nếu có (âm, rung, hiện trên màn hình khóa).
4. **Quyền khác của MIUI**: "Hiển thị trên màn hình khóa" và "Hiển thị cửa sổ bật lên khi chạy ở nền": Bật (cần cho thông báo toàn màn hình của sự kiện quan trọng).
5. **Khóa app ở màn hình đa nhiệm** (kéo thẻ app xuống hoặc nhấn giữ → khóa): tránh bị "dọn dẹp" tắt app.
6. Quyền **báo thức & lời nhắc** (`SCHEDULE_EXACT_ALARM`): app khai báo thêm `USE_EXACT_ALARM` nên thường tự có; nếu chuông trễ, kiểm tra lại mục này.
Những mục trên là hiểu biết chung về MIUI/HyperOS, **chưa được kiểm chứng trên máy Redmi thật trong dự án này**. Cần test tay trên Redmi trước khi coi là đạt (`docs/testing-acceptance.md` mục 11).

**Samsung và máy Android khác:** đặt pin của My Schedule ở "Không hạn chế" (Cài đặt → Ứng dụng → My Schedule → Pin). Ở chế độ khác, máy nằm yên lâu (Doze) có thể chặn mạng, lịch agent thêm sẽ về trễ.

## 3. Nơi đặt secret/biến
| Secret | Nơi đặt |
|---|---|
| Key Gemini/Groq của người dùng | Nhập trong app (SharedPreferences, mã hoá bằng Android Keystore) |
| `GEMINI_API_KEY` build-time | `.env` (plugin secrets, `.env.example` mặc định); `AiConfigHelper` dùng làm key dự phòng |
Không commit `.env`, `local.properties`, keystore thật.

## 4. Release và rollback
- **Chưa có quy trình release.** Hiện trạng release: `isMinifyEnabled = false`, chưa có signing config release, chưa có chiến lược tăng `versionCode`.
- Rollback: chưa có thông tin (chưa phát hành).
- Domain/HTTPS: không áp dụng (không có server).

## 5. Checklist trước khi lên thật (đề xuất, chưa thực hiện)
- [ ] Tạo keystore release, lưu ngoài repo
- [ ] Bật minify/shrink, kiểm tra proguard rules
- [ ] Đặt `HttpLoggingInterceptor` về NONE ở release
- [x] Mã hóa key AI (Keystore, 2026-12-26; đã thử Samsung, chưa thử Redmi)
- [x] Quyết định `allowBackup` và nội dung backup rules (2026-12-27: tắt; `docs/architecture.md` mục 3.6)
- [x] Bỏ `fallbackToDestructiveMigration` (2026-11-21)
- [ ] Chạy toàn bộ test (xem `docs/testing-acceptance.md`)
- [ ] Viết chính sách quyền riêng tư (dữ liệu gửi tới AI, vị trí)
- [x] Sửa README (viết lại 2026-12-12)
