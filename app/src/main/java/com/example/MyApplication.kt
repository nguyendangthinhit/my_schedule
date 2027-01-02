package com.example

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.example.data.AiChatHistoryRepository
import com.example.data.AppDatabase
import com.example.data.EventRepository
import com.example.data.NoteRepository
import com.example.data.StayRepository
import com.example.sync.DataStoreSyncStateStore
import com.example.sync.KeystoreSyncCredentialsStore
import com.example.sync.LiveSync
import com.example.sync.SyncAlarmReceiver
import com.example.sync.SyncApi
import com.example.sync.SyncConnection
import com.example.sync.SyncEngine
import com.example.sync.SyncScheduler
import com.example.util.DateUtils
import com.example.util.NotificationHelper
import com.example.widget.WidgetUpdateHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MyApplication : Application() {
    val database by lazy { AppDatabase.getDatabase(this) }
    val repository by lazy {
        EventRepository(database.scheduleDao(), onLocalWrite = ::requestSyncAfterWrite)
    }
    val aiChatHistory by lazy { AiChatHistoryRepository(database) }
    val stayRepository by lazy { StayRepository(database, onLocalWrite = ::requestSyncAfterWrite) }
    val noteRepository by lazy { NoteRepository(database, onLocalWrite = ::requestSyncAfterWrite) }
    /** Sống lâu hơn màn hình: lần lưu cuối của ghi chú phải chạy xong cả khi màn viết đã đóng. */
    val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val syncCredentials by lazy { KeystoreSyncCredentialsStore(this) }
    val syncState by lazy { DataStoreSyncStateStore(this) }
    val syncEngine by lazy {
        SyncEngine(
            db = database,
            credentials = syncCredentials,
            state = syncState,
            apiFactory = { SyncApi.create(it) },
            onDataChanged = { newEventIds -> NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(this, repository, newEventIds) }
        )
    }
    internal val liveSync by lazy { LiveSync(isOnline = { LiveSync.isOnline(this) }, sync = { syncEngine.sync() }) }
    val syncConnection by lazy {
        SyncConnection(syncEngine, syncCredentials, syncState, apiFactory = { SyncApi.create(it) })
    }

    /** Mỗi lần người dùng ghi: hẹn đồng bộ sau vài giây (doc 14 mục 4.4). */
    private fun requestSyncAfterWrite() = SyncScheduler.requestSync(this, SyncScheduler.AFTER_WRITE_DELAY_SECONDS)

    override fun onCreate() {
        super.onCreate()
        // Toàn app chạy theo giờ Việt Nam (D-24), kể cả sau khi người dùng đổi múi giờ máy
        DateUtils.applyVietnamTimeZone()
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    DateUtils.applyVietnamTimeZone()
                    WidgetUpdateHelper.updateAllWidgets(context)
                }
            },
            IntentFilter(Intent.ACTION_TIMEZONE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        NotificationHelper.createNotificationChannels(this)
        com.example.util.AiConfigHelper.getEffectiveApiKey(this)

        // Đặt lại chuông khi mở app. Không còn nạp lịch mẫu tháng 8/2026 vào dữ liệu thật.
        CoroutineScope(Dispatchers.IO).launch {
            com.example.util.AiConfigHelper.encryptSavedPlainKeys(this@MyApplication)
            NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(this@MyApplication, repository)
        }
        SyncScheduler.schedulePeriodic(this)
        // Tiến trình vừa khởi động (kể cả sau khi bật lại máy hoặc cập nhật app): báo thức cũ có thể đã mất
        SyncAlarmReceiver.schedule(this)
    }
}
