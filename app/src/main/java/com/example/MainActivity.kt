package com.example

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.navigation.AppNavigation
import com.example.ui.theme.MyScheduleTheme
import com.example.util.ThemeMode
import com.example.util.WeatherHelper
import com.example.viewmodel.ScheduleViewModel
import com.example.viewmodel.ScheduleViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private var navigateToExtra by androidx.compose.runtime.mutableStateOf<String?>(null)
  private var editEventIdExtra by androidx.compose.runtime.mutableStateOf<String?>(null)
  private var navigationTrigger by androidx.compose.runtime.mutableStateOf(0L)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    handleIntent(intent)
    // App đang hiện thì tự đồng bộ liên tục; rời màn hình thì dừng, quay lại thì chạy tiếp
    lifecycleScope.launch(Dispatchers.IO) {
      repeatOnLifecycle(Lifecycle.State.STARTED) { (application as MyApplication).liveSync.run() }
    }
    enableEdgeToEdge()
    setContent {
      val repository = (applicationContext as MyApplication).repository
      val scheduleViewModel: ScheduleViewModel = viewModel(factory = ScheduleViewModelFactory(repository))

      // Thời tiết theo vị trí máy: chưa có quyền vị trí thì xin, xong (cấp hay không) vẫn lấy dự báo
      val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
      ) { scheduleViewModel.refreshWeather(this@MainActivity) }

      LaunchedEffect(Unit) {
        scheduleViewModel.initThemeSettings(this@MainActivity)
        scheduleViewModel.initNotificationSettings(this@MainActivity)
        scheduleViewModel.initWeatherSettings(this@MainActivity)
        if (!WeatherHelper.isWeatherEnabled(this@MainActivity)) {
          // Đang tắt thời tiết: không lấy vị trí, không gọi dịch vụ
        } else if (!WeatherHelper.hasLocationPermission(this@MainActivity)) {
          locationPermissionLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
          )
        } else {
          scheduleViewModel.refreshWeather(this@MainActivity)
        }
      }

      // Lần đầu đã lấy ở trên; quay lại app thì chỉ lấy khi dự báo đã cũ
      var openedBefore by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
      LifecycleStartEffect(Unit) {
        if (openedBefore) scheduleViewModel.refreshWeatherIfStale(this@MainActivity)
        openedBefore = true
        onStopOrDispose { }
      }

      val themeMode by scheduleViewModel.themeMode.collectAsState()
      val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
      }

      MyScheduleTheme(darkTheme = isDark) {
        val focusManager = LocalFocusManager.current
        Box(
          modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
              detectTapGestures(
                onTap = {
                  focusManager.clearFocus()
                }
              )
            }
        ) {
          AppNavigation(
            viewModel = scheduleViewModel,
            navigateTo = navigateToExtra,
            editEventId = editEventIdExtra,
            navigationTrigger = navigationTrigger
          )
        }
      }
    }
  }

  /** Mở app hoặc quay lại foreground: đồng bộ ngay (doc 14 mục 4.4); chưa có token thì worker bỏ qua. */
  override fun onStart() {
    super.onStart()
    com.example.sync.SyncScheduler.requestSync(this)
  }

  /** Rời app: vòng tự đồng bộ 15 giây dừng, từ đây báo thức 15 phút lo tiếp. */
  override fun onStop() {
    super.onStop()
    com.example.sync.SyncAlarmReceiver.schedule(this)
  }

  override fun onNewIntent(intent: android.content.Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIntent(intent)
  }

  private fun handleIntent(intent: android.content.Intent?) {
    if (intent != null) {
      val nav = intent.getStringExtra("NAVIGATE_TO")
      val action = intent.getStringExtra("action") ?: intent.action
      val dataStr = intent.data?.toString() ?: ""
      val eventId = if (intent.hasExtra("EDIT_EVENT_ID")) {
        intent.getStringExtra("EDIT_EVENT_ID")
      } else {
        intent.getStringExtra("event_id")
      }

      if (action == "ADD_EVENT" || action == "com.example.action.ADD_EVENT" || nav == "add_event" || dataStr.contains("/add")) {
        navigateToExtra = "add_event"
        editEventIdExtra = null
      } else if (action == "OPEN_HOME" || action == "com.example.action.NAVIGATE_HOME" || nav == "home" || dataStr.contains("/home")) {
        navigateToExtra = "home"
        editEventIdExtra = null
      } else if (!eventId.isNullOrBlank()) {
        editEventIdExtra = eventId
        navigateToExtra = null
      } else {
        navigateToExtra = "home"
        editEventIdExtra = null
      }
      navigationTrigger = System.currentTimeMillis()
    }
  }
}

