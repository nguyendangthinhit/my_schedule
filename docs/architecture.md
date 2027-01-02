# My Schedule – Kiến trúc, Database, Bảo mật (mô tả DỰ ÁN CŨ; user đã duyệt 2026-11-20)

Gộp 3 loại document: (1) Kiến trúc tổng thể, (5) Database, (7) Bảo mật và dữ liệu.
Ngày rà soát code: 2026-11-20. Code là source of truth. Mục "chưa có thông tin" chờ user bổ sung.

---

## PHẦN 1. KIẾN TRÚC TỔNG THỂ

### 1.1 Mục tiêu và nguyên tắc
- Ứng dụng Android quản lý lịch trình cá nhân (ngày/tuần/tháng/năm, lịch âm VN, thời tiết, widget) kèm trợ lý AI.
- **Room (SQLite trên máy) là bản làm việc chính.** Widget, chuông báo và chế độ offline đọc từ Room.
- Xóa luôn là xóa mềm (`deleted_at`), mọi bản ghi có `updated_at` và cờ `dirty` để chuẩn bị đồng bộ.
- AI chỉ đề xuất; người dùng xác nhận (thẻ chọn lịch, thẻ xác nhận xóa) rồi app mới ghi/xóa.

### 1.2 Vai trò người dùng
- Hiện tại: **một người dùng duy nhất trên mỗi thiết bị**, không có tài khoản, không phân quyền.
- Dự kiến (chưa code, theo `note.txt` và `my-schedule-sync-app-tasks.md`): agent bên ngoài (ví dụ Telegram) ghi lịch qua server. Chưa có thông tin chi tiết về vai trò này.

### 1.3 Công nghệ
| Mục | Giá trị (bằng chứng) |
|---|---|
| Nền tảng | Android native, Kotlin, Jetpack Compose, Material 3 |
| SDK | minSdk 28, targetSdk 36 (`app/build.gradle.kts`) |
| Package | `com.aistudio.myschedule.xcvtq` |
| Kiến trúc | MVVM + Repository (`viewmodel/`, `data/EventRepository.kt`) |
| Lưu trữ | Room, DB `schedule_database`, version 8 (`AppDatabase.kt`) |
| Mạng | Retrofit: Gemini, Groq, Open-Meteo, Nager.Date |
| Chuông báo | AlarmManager + NotificationManager (`util/NotificationHelper.kt`, `NotificationReceiver.kt`; `BootReceiver.kt` đặt lại chuông sau khởi động lại máy/cập nhật app); sự kiện quan trọng: kênh riêng + full-screen intent + `ImportantEventActivity` |

### 1.4 Thành phần và trách nhiệm
| Thành phần | Vị trí | Trách nhiệm |
|---|---|---|
| UI | `ui/screens`, `ui/components`, `ui/navigation` | Màn hình Compose; điều hướng có `welcome`, `main`, `add_event` và các màn con |
| ViewModel | `viewmodel/` (ScheduleViewModel, AIChatViewModel, AIWeeklyReviewViewModel, DashboardViewModel), `viewmodels/EventViewModel.kt` | Trạng thái màn hình, gọi Repository, gọi AI |
| Repository | `data/EventRepository.kt`, `DashboardRepository.kt` | Điểm ghi tập trung (đặt `updated_at`, `dirty`, xóa mềm) |
| DAO/Entity | `data/dao`, `data/entities` | Truy cập Room |
| AI | `network/GeminiApiService.kt`, `GroqApiService.kt`, `util/AiConfigHelper.kt`, `util/AIScheduleContextHelper.kt` | Gọi model, xoay key, failover; dựng ngữ cảnh lịch cho AI |
| Thời tiết / ngày lễ | `network/Weather*`, `CalendarApiService.kt`, `CalendarSyncRepository.kt` | Lấy dữ liệu công khai, cache vào Room. Thời tiết lỗi thì giữ bản cũ, không tự dựng số |
| Widget | `widget/` (3 provider: Small, Compact, Micro) | Hiển thị lịch ở màn hình chính |
| Phân tích | `analytics/AnalyticsEngine.kt` | Thống kê năng suất |

### 1.5 Cấu trúc trang
Bottom navigation 5 tab: Việc cần làm, Lịch trình, Trợ lý AI, Ghi chú, Cài đặt. Thống kê mở bằng nút ở đầu màn Lịch trình. Chi tiết tính năng từng tab xem `project_state.md` §2 (còn đúng phần tính năng; phần kỹ thuật trong file đó đã cũ).

### 1.6 Dữ liệu thuộc về ai
- Lịch, danh mục, nhắc nhở, lịch sử hoàn thành: **thuộc người dùng, lưu trên thiết bị**.
- Dữ liệu công khai (thời tiết, ngày lễ): cache cục bộ, không thuộc người dùng.
- Server riêng: **chưa có**.

### 1.7 Sơ đồ tổng quan
```
UI (Compose) ──> ViewModel ──> EventRepository ──> Room (schedule_database v11)
     │                │                                   ▲
     │                ├──> AI: Gemini / Groq (HTTPS)       │
     │                └──> Weather / Holidays (HTTPS)      │
     └── Widget, AlarmManager ── đọc ─────────────────────┘
sync/SyncEngine (WorkManager) ── HTTPS /sync/v1 ──> agent lịch ──> Supabase (agent lịch chưa có server)
```

### 1.8 Hiện trạng so với đích
| Hạng mục | Hiện trạng | Đích |
|---|---|---|
| Schema sẵn sàng sync (UUID, `updated_at`, `deleted_at`, `dirty`, tên cột theo doc 13) | Đã có (Room v7) | |
| Xóa mềm qua Repository | Đã có (`EventRepository.deleteEventById`) | |
| Đồng bộ với agent lịch (doc 14) | Code app có (`sync/`): push/pull, con trỏ, xung đột, token Keystore; tự chạy sau khi ghi 2 giây, 15 giây một lần khi app đang mở, 15 phút một lần khi app đóng (WorkManager). Kết nối bằng quét QR trong Cài đặt. Agent lịch đã chạy từ 2026-12-28 | Sync hai chiều qua API agent lịch, không nối thẳng Supabase (D-08) |
| Phiên bản web, agent | Chưa có | Ý tưởng trong `note.txt` |
| Sự kiện quan trọng nổi toàn màn hình | Đã có (2026-11-20, user test tay đạt 2026-11-21): cờ `is_important`, kênh thông báo `schedule_event_channel_important`, `util/ImportantEventActivity.kt` | |

Truy vấn đọc trong `ScheduleDao.kt` đã lọc `deleted_at IS NULL` (kể cả JOIN với `boards`); chỉ `getEventByIdIncludeDeleted` và một truy vấn board theo id có chủ ý lấy cả bản đã xóa. Chưa kiểm tra các truy vấn ngoài DAO (widget, analytics).

---

## PHẦN 2. DATABASE

### 2.1 Bảng và quan hệ
```
boards 1 ──< events 1 ──< reminders
                      └──< event_completions
holidays, weather_forecasts, weather_hours: độc lập (cache)
```
Khóa ngoại `events.board_id`, `reminders.event_id`, `event_completions.event_id` đều `ON DELETE CASCADE` (vì xóa mềm nên cascade thật hầu như không chạy).

| Bảng | Cột quan trọng | Sync? |
|---|---|---|
| `boards` | `id` (UUID), `name`, `color_hex`, `is_visible`, `sort_order`, `updated_at`, `deleted_at`, `dirty` (snake_case từ v7) | Có |
| `events` | `id`, `title`, `description`, `board_id`, `date` (yyyy-MM-dd; tên `start_date` đến v6), `start_time`/`end_time` (HH:mm), `is_all_day`, `repeat_rule` (NONE/DAILY/WEEKLY/MONTHLY), `repeat_days`, `repeat_end_date`, `is_completed`, `has_reminder`, `is_important` (mặc định 0, v5), `location`, `reminder_note`, `source` (mặc định `app`), `external_id` (v6; unique cặp `source`+`external_id`), `created_at`, `updated_at`, `deleted_at`, `dirty` | Có |
| `reminders` | `id`, `event_id`, `remind_before_minutes`, `is_triggered`, `notification_id`, + 3 cột sync | Có |
| `event_completions` | `id`, `event_id`, `occurrence_date`, `is_completed`, `completed_at`, + 3 cột sync | Có |
| `sync_rejections` | `table_name`, `row_id`, `updated_at`, `error` (v7; dòng bị agent lịch từ chối, không gửi lại tới khi sửa) | Không (cục bộ) |
| `ai_conversations` | `id` (UUID), `title` (câu hỏi đầu, tối đa 60 ký tự), `created_at`, `updated_at` (v8) | Không (cục bộ) |
| `ai_chat_messages` | `id`, `conversation_id` (FK, xoá theo cuộc chat), `role` (`user`/`model`), `text`, `created_at` (v8; chỉ chữ, không lưu thẻ đề xuất) | Không (cục bộ) |
| `stays` | `id` (UUID), `place_name`, `start_at`, `end_at` (`yyyy-MM-ddTHH:mm` giờ Việt Nam, `end_at` không tính vào chặng), `color_hex`, `created_at`, `updated_at`, `deleted_at`, `dirty` (v9; nơi ở theo chặng, các chặng không chồng nhau) | Có (doc 14, bảng thứ năm; chặng kéo về có thể chồng nhau, vẫn lưu và hiện cả hai) |
| `notes` | `id` (UUID), `title`, `body`, `label`, `is_pinned`, `created_at`, `updated_at`, `deleted_at` (ở Thùng rác), `dirty`; chỉ ở máy: `base_updated_at` (bản server đã thấy), `base_text_hash`, `base_is_pinned` (chữ và ghim của bản đó), `unanswered` (các bản đã gửi mà chưa có câu trả lời) (v11) | Có, chạy sau khi lịch đã đẩy và kéo xong; hai nơi cùng sửa chữ thì giữ cả hai bản, một bên chỉ đổi ghim thì gộp (`docs/agent-chinh/notes-design-web-and-app.md` mục 3) |
| `holidays` | `id` (Int tự tăng), `date`, `name`, `source`, `is_lunar_based`, `last_synced_at` | Không |
| `weather_forecasts` | `date` (khóa), `tempMin`, `tempMax`, `weatherCode`, `rainChance`, `updatedAt`; thiếu số nào thì để null | Không |
| `weather_hours` | `time` (khóa, `yyyy-MM-ddTHH:mm`), `temperature`, `rainChance`, `rain`, `cloudCover`, `weatherCode`; buổi tính lúc hiện (`models/DayWeather.kt`) | Không |

### 2.2 Quy ước
- Khóa chính bảng sync: UUID dạng String. 10 danh mục mặc định có UUID cố định (`data/DefaultBoards.kt`, dạng `00000000-0000-4000-a000-0000000000NN`).
- Thời gian ghi: epoch ms (Long). Ngày: chuỗi ISO. Giờ: "HH:mm".
- Tên cột: `boards` dùng camelCase, các bảng khác snake_case (code hiện tại, không nhất quán).
- **Quyết định user (2026-11-20): chuẩn là snake_case.** Áp dụng cho dự án mới; code cũ chưa đổi.

### 2.3 Migration
- Khai báo trong `AppDatabase.kt`: `MIGRATION_2_3`, `MIGRATION_3_4` (số → UUID, thêm cột sync), `MIGRATION_4_5` (thêm `events.is_important`), `MIGRATION_5_6` (thêm `location`, `reminder_note`, `source`, `external_id` + unique index). Schema xuất ra `app/schemas/.../6.json` (`exportSchema = true`).
- AutoMigration 6→7, 7→8, 8→9 (v9 thêm bảng `stays`), 9→10 (thêm `weather_hours`, bỏ cột chữ của `weather_forecasts` và xoá dự báo cũ vì có thể là số bịa), 10→11 (thêm bảng `notes`).
- Đã bỏ `fallbackToDestructiveMigration` (2026-11-21): thiếu/lỗi migration thì app báo lỗi, không xóa dữ liệu. Mọi đổi schema sau này bắt buộc có migration và test.
- Migration test: có (`app/src/test/java/com/example/data/Migration3To4Test.kt`, `SoftDeleteAndRepositoryTest.kt`).

### 2.4 Bảng/cột chưa dùng
Chưa rà soát. Chưa có thông tin.

---

## PHẦN 3. BẢO MẬT VÀ DỮ LIỆU

### 3.1 Ranh giới tin cậy
- Tin cậy: tiến trình app và Room trong bộ nhớ riêng của app.
- Không tin cậy: phản hồi của AI (chỉ là đề xuất, có bước xác nhận), phản hồi API thời tiết/ngày lễ.

### 3.2 Dữ liệu nhạy cảm và nơi lưu
| Dữ liệu | Nơi lưu | Ghi chú |
|---|---|---|
| Lịch, ghi chú, địa điểm | Room, bộ nhớ riêng của app | Không mã hóa |
| API key Gemini/Groq (người dùng nhập) | `SharedPreferences`, mã hoá AES-GCM (`AiKeyVault.kt`) | Khoá nằm trong Android Keystore; khôi phục sang máy khác phải nhập lại key |
| Vị trí GPS | Dùng để lấy thời tiết (quyền FINE/COARSE, xin khi mở app nếu đang bật thời tiết) | Chỉ gửi tọa độ cho Open-Meteo; tọa độ lần trước lưu trong `app_weather_prefs`, dùng khi lấy dự báo ở nền (không hỏi vị trí ở nền). AI chat nhận số dự báo khi được hỏi thời tiết, không nhận tọa độ |

### 3.3 Dữ liệu rời khỏi thiết bị
- Khi hỏi AI: nội dung chat và một phần lịch (từ 14 ngày trước trở đi, tối đa 200 mục, bỏ Ngày lễ) gửi tới Google Gemini hoặc Groq.
- Gemini: API key gửi dạng query param `key=` (`GeminiApiService.kt:60`), có thể lọt vào log proxy.
- Thời tiết (Open-Meteo), ngày lễ (date.nager.at): gửi request công khai.
- Câu "không gửi dữ liệu ra bên thứ ba" trong `project_state.md` §4.2 chỉ đúng khi không dùng AI; sẽ sai hoàn toàn khi có Supabase.

### 3.4 Mối đe dọa và nơi xử lý
| Mối đe dọa | Xử lý hiện tại |
|---|---|
| AI xóa/ghi sai | Thẻ xác nhận trước khi xóa/thêm (`AIDeletionConfirmCard`) |
| Lộ API key | Mã hoá khi lưu trên máy (2026-12-26); nhắc người dùng tự tạo lại key khi lộ |
| Log lộ nội dung lịch/key | Đã giảm 2026-12-11: không log tiền tố key; Gemini (key trong URL) và thời tiết (toạ độ trong URL) không log HTTP; Groq, ngày lễ log BASIC (dòng request/response, không header, không nội dung). Còn log `finishReason` |
| Backup đám mây | Tắt (`allowBackup="false"`, 2026-12-27); xem mục 3.6 |
| Bản release | `isMinifyEnabled = false`; chưa có cấu hình release riêng |

### 3.5 Phân quyền
Không có (một người dùng). Quyền Android: INTERNET, ACCESS_NETWORK_STATE, FINE/COARSE_LOCATION, POST_NOTIFICATIONS, VIBRATE, SCHEDULE_EXACT_ALARM, USE_EXACT_ALARM, USE_FULL_SCREEN_INTENT (Android 14+ người dùng có thể phải cấp trong Cài đặt).

### 3.6 Lưu trữ, xóa, sao lưu
- Xóa mềm, chưa có job dọn bản ghi đã xóa (hoãn theo tasks.md Bước 2.4).
- Sao lưu: Android Auto Backup tắt (`allowBackup="false"`). Bản ngoài điện thoại của lịch là agent lịch (Supabase) sau khi nối đồng bộ; trước đó gỡ app là mất lịch. Lịch sử chat AI, thống kê, cài đặt chỉ có trên máy.
- Chuyển máy trực tiếp trên Android 12+ có thể vẫn chép dữ liệu app dù đã tắt sao lưu, nên `xml/data_extraction_rules` (Android 12+) và `xml/backup_rules` (Android 11 trở xuống) vẫn loại `gemini_ai_prefs.xml`, `calendar_sync_credentials.xml`, `datastore/calendar_sync_state.preferences_pb`. Sửa thì sửa cả hai.

### 3.7 Nơi giữ secret
- Hiện: key AI mã hoá trong SharedPreferences (mục 3.2); `.env` cho key đặt sẵn khi build (`GEMINI_API_KEY`, `AiConfigHelper` đọc qua `BuildConfig`).
- Chưa có thông tin: chính sách quyền riêng tư gửi người dùng.

---

## Câu hỏi mở cho user
1. Có chấp nhận ghi "một người dùng/thiết bị" ở §1.2 không? Vai trò agent/web mô tả thêm gì?
2. Chốt quy ước tên cột (camelCase của `boards` hay snake_case)?
3. Có muốn bỏ `fallbackToDestructiveMigration` sau này không (ghi vào DECISIONS khi chốt)?
