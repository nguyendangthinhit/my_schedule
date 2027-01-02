# CODEBASE_OVERVIEW

> Bản đồ code "chứa gì, chạy thế nào", lập từ code ngày 2026-11-20. Khi tài liệu khác code thì code đúng. Không ghi tiến độ (xem `TASK_STATE.md`), trạng thái (`PROJECT_STATE.md`), lý do quyết định (`DECISIONS.md`). Document chi tiết: `docs/doc-map.md`.

## 1. Project làm gì
App Android native "My Schedule": quản lý lịch (việc cần làm, lịch ngày/tuần/tháng/năm, lịch âm VN, thời tiết, widget) kèm trợ lý AI (Gemini/Groq). Một app, không server riêng. Dữ liệu ở Room trên máy. Điều hướng: `NavHost` start `main` (`ui/navigation/AppNavigation.kt`), `MainScreen` có 5 tab (home, calendar, AI, notes, settings), `stats` mở từ đầu màn calendar; route khác: `welcome` (không còn là điểm bắt đầu), `add_event`, màn chi tiết danh mục.

## 2. Công nghệ và cách chạy
- Kotlin, Jetpack Compose + Material 3, MVVM + Repository, Room (KSP), Retrofit + Moshi + OkHttp, Coroutines/StateFlow. minSdk 28, targetSdk 36, namespace `com.example`, applicationId `com.aistudio.myschedule.xcvtq`.
- Build: **không có `gradlew`**; dùng Gradle 9.3.1 đã cache + JDK của Android Studio (lệnh trong `docs/deployment.md`). `installDebug`, `:app:testDebugUnitTest`, `assembleDebug`.
- Env: `.env` (plugin secrets, `.env.example`), `local.properties`. Key AI do người dùng nhập trong app.
- Không có: CI, backend, DataStore, Supabase, test UI thực chất (`androidTest` chưa rà).

## 3. Cấu trúc thư mục
```
app/src/main/java/com/example/
  MainActivity.kt, MyApplication.kt   Application: tạo DB/Repository, kênh thông báo, seed mẫu, đặt lại chuông + widget
  data/            AppDatabase (v11, migrations), NoteRepository (ghi chú, lưu từ màn viết), AiChatHistoryRepository (lịch sử chat AI), StayRepository (nơi ở theo chặng; `util/SlotFinder.kt` dùng để tính giờ họp), EventRepository (ghi tập trung), DashboardRepository,
                   DefaultBoards (UUID cố định 10 danh mục), SampleDataSeeder, TimeProvider
  data/dao/        ScheduleDao (mọi truy vấn)    data/entities/  Board, Event, Reminder, EventCompletion, Holiday, WeatherForecast + WeatherHour, Stay
  models/          Event, EventInstance, Stay, DayWeather, ai/AISuggestedScheduleItem, dashboard/*
  sync/            Đồng bộ với agent lịch (doc 14): SyncApi, SyncEngine, NoteStaleResolver (xung đột ghi chú: giữ cả hai bản), SyncDao, SyncRowMappers, SyncTables, SyncWorker/SyncScheduler, LiveSync (vòng tự đồng bộ khi app đang mở), SyncAlarmReceiver (báo thức 15 phút khi app đóng), SyncConnection + SyncQrPayload (kết nối bằng QR), token Keystore, con trỏ DataStore. UI: `ui/components/SyncSettingsCard.kt` + `viewmodel/SyncSettingsViewModel.kt`
  network/         GeminiApiService, GroqApiService, WeatherApiService(+SyncRepository), WeatherRefresh (lấy dự báo khi mở app và ở nền), CalendarApiService(+SyncRepository)
  util/            AiConfigHelper (key, model, failover), AIScheduleContextHelper, NotificationHelper/Receiver, BootReceiver (đặt lại chuông sau khởi động lại/cập nhật),
                   ImportantEventActivity (màn hình nổi cho sự kiện quan trọng),
                   DateUtils (EVENT_ZONE, applyVietnamTimeZone), LunarCalendarHelper, ThemeHelper, WeatherHelper, WeatherLocationResolver (toạ độ thời tiết), AiWeatherContext (dự báo gửi cho AI khi được hỏi)
  viewmodel/       NotesViewModel, NoteEditor (ghi chú đang mở: tự lưu, nút AI gọi `util/NoteAiWriter`, theo kịp khi đồng bộ thay dòng), ScheduleViewModel, AIChatViewModel, AIWeeklyReviewViewModel, DashboardViewModel
  viewmodels/      EventViewModel (thư mục thứ hai, tên gần giống)
  ui/screens/      Notes (kèm ui/components/notes/), Home, Calendar, AI, AIStudyPlanner, AIWeeklyReview, AddEvent, CategoryDetail, DashboardOverview, Stats, Settings, Welcome, Main
  ui/components/   EventDetailSheet, DeleteConfirmationDialog, dashboard/
  widget/          3 provider (Small 2x2, Compact 4x2, Micro 2x1), ActionReceiver, Service, DataHelper, Renderer
  analytics/       AnalyticsEngine
app/schemas/       Room schema export (4.json ... 7.json)     app/src/test/  unit test (xem docs/testing-acceptance.md)
```

## 4. Entry point, state
`MainActivity` → `AppNavigation` → `MainScreen`/`add_event`. `MyApplication` giữ `database` và `repository` (lazy), ViewModel lấy từ đây; `onCreate` đặt múi giờ mặc định của tiến trình là Asia/Ho_Chi_Minh và đặt lại khi nhận `ACTION_TIMEZONE_CHANGED`. Thời tiết làm mới từ `MainActivity` khi mở app (xin quyền vị trí trước nếu chưa có) và khi quay lại app nếu dự báo quá 1 giờ; hiện bằng `ui/components/WeatherViews.kt`, tính buổi ở `models/DayWeather.kt`. Cài đặt (theme, key AI, bật/tắt chuông, lịch âm, thời tiết) trong SharedPreferences (`AiConfigHelper`, `NotificationHelper`, `ThemeHelper`). Cờ seed mẫu: `sample_data_prefs`.

## 5. Module chính
| Component | Vai trò / nguồn dữ liệu |
|---|---|
| `EventRepository` | Điểm ghi duy nhất: đặt `updated_at`, `dirty`; xóa mềm event + reminder + completion |
| `ScheduleDao` | Truy vấn lọc `deleted_at IS NULL`, JOIN `boards` |
| `AIChatViewModel` | Dựng prompt, gọi Gemini/Groq, failover, tách `schedule_json`/`delete_json`, `parsePastedSchedule` |
| `AiConfigHelper` | Danh sách key, xoay key (`runWithKeys`), catalog model |
| `AiErrorClassifier` | Phân loại lỗi AI (key sai, giới hạn, quá tải, khác), soạn câu báo cho chat, Study Planner, Weekly Review, che key |
| `AiKeyVault`, `KeystoreCipher` | Lưu key AI đã mã hoá, chuyển key dạng thô của bản cũ; bộ mã hoá Keystore dùng chung với token đồng bộ |
| `AIScheduleContextHelper` | Đưa lịch Room vào prompt (mã E#), `answerDirectLocally` |
| `NotificationHelper` | Đặt/hủy AlarmManager, `rescheduleAllAlarmsAndRefreshWidgets`; 3 kênh (sound, silent, important); `showImportantNotification` (heads-up + full-screen intent), `canUseFullScreenIntent` |

## 6. Data flow
Thao tác UI → ViewModel → `EventRepository` → Room → Flow → UI. Sau ghi: đặt lại chuông và làm mới widget; `EventRepository.onLocalWrite` hẹn đồng bộ sau 2 giây; app đang hiện thì `LiveSync` (chạy từ `MainActivity`) đồng bộ 15 giây một lần. Đồng bộ: `SyncWorker` → `SyncEngine` đẩy dòng dirty rồi kéo theo con trỏ (boards → events → reminders → event_completions → stays; `stays` không đụng chuông/widget), rồi mới tới `notes` (đẩy, kéo riêng; luật xung đột khác, xem `NoteStaleResolver`); có thay đổi thì đặt lại chuông + widget. Chưa có token thì bỏ qua (offline như cũ). AI: tin nhắn + lịch Room → Gemini/Groq → thẻ UI → người dùng xác nhận → Repository. Thời tiết/ngày lễ: API → Room (cache) → UI.

## 7. Database
Room `schedule_database` v11 (10→11 thêm `notes`). Migration `MIGRATION_2_3`, `MIGRATION_3_4`, `MIGRATION_4_5` (thêm `events.is_important`), `MIGRATION_5_6` (thêm `location`, `reminder_note`, `source`, `external_id`), AutoMigration 6→7 (`events.start_date`→`date`, `boards` snake_case, bảng `sync_rejections`; Room dựng lại bảng vì minSdk 28 chưa có RENAME COLUMN) trong `AppDatabase.kt`; không còn `fallbackToDestructiveMigration`. Bảng và cột: `docs/architecture.md` Phần 2. AutoMigration 7→8 thêm `ai_conversations`, `ai_chat_messages`; 8→9 thêm `stays`; 9→10 thêm `weather_hours`, dọn `weather_forecasts`. Bảng sync: boards, events, reminders, event_completions, stays; cache: holidays, weather_forecasts, weather_hours; chỉ cục bộ: sync_rejections, ai_conversations, ai_chat_messages.

## 8. Xác thực và phân quyền
Không có tài khoản. Quyền Android: INTERNET, vị trí, POST_NOTIFICATIONS (xin ở `MainScreen`, `SettingsScreen`), báo thức chính xác, USE_FULL_SCREEN_INTENT (Android 14+ có thể cần cấp trong Cài đặt).

## 9. Flow nghiệp vụ
1. Thêm sự kiện: AddEvent → Repository.insertEvent → chuông + widget.
2. Hoàn thành: toggle → `event_completions` theo ngày.
3. AI lên lịch: dán → AI → `AiProposalChecker` (đối chiếu mã xóa, gắn cảnh báo trùng/đụng giờ, sai nơi ở qua `util/PlaceWarning.kt`) → thẻ chọn/thẻ xác nhận xóa → người dùng bấm → Repository.
4. AI xóa: `delete_json` → thẻ xác nhận → `deleteEvents` (xóa mềm).
5. Failover: lỗi key → xoay key → đổi model → đổi nhà cung cấp → `parsePastedSchedule` cục bộ.
6. Nhắc việc: AlarmManager → `NotificationReceiver` → thông báo/chuông. Sự kiện `is_important`: → kênh `schedule_event_channel_important` + full-screen intent → `ImportantEventActivity` (đã Đã xem / Hoàn thành / Mở app).
Chi tiết: `docs/user-workflow.md`.

## 10. Mức độ hoàn thiện
Xem `PROJECT_STATE.md`. Phần mô phỏng: `SampleDataSeeder` chỉ còn danh sách lịch mẫu cũ cho migration 6→7 (không nạp vào cài đặt mới); `WelcomeScreen` nút đăng nhập là `TODO`.

## 11. Dependency
- Dùng: Compose, Room, Retrofit/Moshi/OkHttp (+logging-interceptor), Coroutines, Navigation, Lifecycle, WorkManager, DataStore, zxing-android-embedded (quét QR, không cần Google Play Services). Test: Robolectric, MockWebServer (agent lịch giả).
- Firebase và plugin `google.services` đã gỡ (2026-12-11). Camera, Coil, location (Play Services): đã comment.

## 12. Rủi ro và chưa nhất quán trong code
1. Hai thư mục ViewModel: `viewmodel/` và `viewmodels/`.
2. Tên cột lệch: `boards` camelCase, bảng khác snake_case.
3. File UI rất lớn: `CalendarScreen.kt` 2891, `AIStudyPlannerScreen.kt` 2341, `SettingsScreen.kt` 1710, `AIScreen.kt` 1609 dòng (rule dự án: <200 dòng).
4. (đã xử lý 2026-11-21) không còn `fallbackToDestructiveMigration`; migration lỗi sẽ làm app báo lỗi.
5. Không thấy `BOOT_COMPLETED` receiver trong `AndroidManifest.xml`; chuông chỉ đặt lại khi mở app (`MyApplication.onCreate`). Chưa kiểm chứng trên máy.
6. (đã xử lý 2026-12-26) lỗi AI phân loại bằng `AiErrorClassifier`.

## 13. Thứ tự nên đọc code
`AppDatabase.kt` → `entities/*` → `ScheduleDao.kt` → `EventRepository.kt` → `MyApplication.kt` → `AppNavigation.kt`/`MainScreen.kt` → `NotificationHelper.kt` → `AiConfigHelper.kt` → `AIChatViewModel.kt` → `AIScheduleContextHelper.kt` → `widget/*`.

## 14. Source of truth
Code, `AppDatabase.kt`/`app/schemas`, `build.gradle.kts`, `AndroidManifest.xml` > `docs/*` > ghi chú rời (`project_state.md` phần kỹ thuật đã cũ). Kiểm tra lại code trước khi implement.
