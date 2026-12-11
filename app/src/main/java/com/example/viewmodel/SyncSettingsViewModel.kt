package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MyApplication
import com.example.sync.SyncConnection
import com.example.sync.SyncOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI

/** Trạng thái mục "Đồng bộ lịch" trong Cài đặt (doc 14 mục 4.4, 7, 8.1). */
data class SyncSettingsUiState(
    val connectedHost: String? = null,
    val authFailed: Boolean = false,
    val lastRunAt: Long? = null,
    val lastRunOk: Boolean? = null,
    val lastRunMessage: String? = null,
    val pendingRows: Int = 0,
    val rejectedRows: Int = 0,
    val clockSkewMs: Long? = null,
    val busy: Boolean = false,
    val notice: String? = null
)

class SyncSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MyApplication
    private val _state = MutableStateFlow(SyncSettingsUiState())
    val state: StateFlow<SyncSettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            app.syncState.snapshot.collect { snap ->
                _state.update {
                    it.copy(
                        authFailed = snap.authFailed, lastRunAt = snap.lastRunAt, lastRunOk = snap.lastRunOk,
                        lastRunMessage = snap.lastRunMessage, clockSkewMs = snap.clockSkewMs
                    )
                }
                refreshLocalCounts()
            }
        }
    }

    fun onQrScanned(contents: String?) = runBusy {
        when (val result = app.syncConnection.connectFromQr(contents)) {
            is SyncConnection.Result.Ok -> "Đã kết nối agent lịch" + skewNotice(result.clockSkewMs)
            is SyncConnection.Result.Error -> result.message
        }
    }

    fun syncNow() = runBusy {
        when (val outcome = app.syncEngine.sync()) {
            is SyncOutcome.Success -> "Đồng bộ xong"
            is SyncOutcome.Skipped -> "Chưa đồng bộ: ${outcome.reason}"
            SyncOutcome.AuthFailed -> "Token bị từ chối, hãy quét lại mã QR"
            is SyncOutcome.Failed -> "Đồng bộ lỗi: ${outcome.message}"
        }
    }

    fun checkConnection() = runBusy {
        when (val result = app.syncConnection.checkCurrent()) {
            is SyncConnection.Result.Ok -> "Kết nối ổn" + skewNotice(result.clockSkewMs)
            is SyncConnection.Result.Error -> result.message
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }

    private fun skewNotice(skewMs: Long?) =
        if (SyncConnection.isSkewTooLarge(skewMs)) ". Đồng hồ máy lệch giờ server, hãy bật giờ tự động" else ""

    private fun runBusy(action: suspend () -> String) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, notice = null) }
        viewModelScope.launch {
            val notice = try {
                withContext(Dispatchers.IO) { action() }
            } catch (e: Exception) {
                "Lỗi: ${e.javaClass.simpleName}"
            }
            refreshLocalCounts()
            _state.update { it.copy(busy = false, notice = notice) }
        }
    }

    private suspend fun refreshLocalCounts() {
        val (host, pending, rejected) = withContext(Dispatchers.IO) {
            val host = app.syncCredentials.load()?.baseUrl?.let { runCatching { URI(it).host }.getOrNull() ?: it }
            val dao = app.database.syncDao()
            Triple(host, dao.dirtyCount(), dao.rejectionCount())
        }
        _state.update { it.copy(connectedHost = host, pendingRows = pending, rejectedRows = rejected) }
    }
}
