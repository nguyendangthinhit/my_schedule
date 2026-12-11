package com.example

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.example.data.AppDatabase
import com.example.data.EventRepository
import com.example.data.SampleDataSeeder
import com.example.sync.DataStoreSyncStateStore
import com.example.sync.KeystoreSyncCredentialsStore
import com.example.sync.SyncApi
import com.example.sync.SyncConnection
import com.example.sync.SyncEngine
import com.example.sync.SyncScheduler
import com.example.util.DateUtils
import com.example.util.NotificationHelper
import com.example.widget.WidgetUpdateHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MyApplication : Application() {
    val database by lazy { AppDatabase.getDatabase(this) }
    val repository by lazy {
        // Mỗi lần người dùng ghi: hẹn đồng bộ sau vài giây (doc 14 mục 4.4)
        EventRepository(database.scheduleDao(), onLocalWrite = {
            SyncScheduler.requestSync(this, SyncScheduler.AFTER_WRITE_DELAY_SECONDS)
        })
    }
    val syncCredentials by lazy { KeystoreSyncCredentialsStore(this) }
    val syncState by lazy { DataStoreSyncStateStore(this) }
    val syncEngine by lazy {
        SyncEngine(
            db = database,
            credentials = syncCredentials,
            state = syncState,
            apiFactory = { SyncApi.create(it) },
            onDataChanged = { NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(this, repository) }
        )
    }
    val syncConnection by lazy {
        SyncConnection(syncEngine, syncCredentials, syncState, apiFactory = { SyncApi.create(it) })
    }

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

        // Seed sample data for August 2026 if not already seeded and reschedule alarms
        CoroutineScope(Dispatchers.IO).launch {
            SampleDataSeeder.seedSampleDataIfNeeded(this@MyApplication, repository)
            NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(this@MyApplication, repository)
        }
        SyncScheduler.schedulePeriodic(this)
    }
}
