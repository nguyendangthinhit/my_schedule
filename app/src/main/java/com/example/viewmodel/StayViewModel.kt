package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.StayRepository
import com.example.data.StaySaveResult
import com.example.models.Stay
import com.example.models.StayCalendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime

class StayViewModel(private val repository: StayRepository) : ViewModel() {

    val stays: StateFlow<List<Stay>> = repository.stays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** [onDone] nhận null khi đã lưu, hoặc câu báo lỗi để hiện trong form. */
    fun save(
        id: String?,
        placeName: String,
        start: LocalDateTime,
        end: LocalDateTime,
        colorHex: String,
        onDone: (error: String?) -> Unit
    ) {
        viewModelScope.launch {
            val error = try {
                describe(repository.save(id, placeName, start, end, colorHex))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Stay", "Save stay failed", e)
                "Không lưu được nơi ở, bạn thử lại nhé."
            }
            onDone(error)
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            try {
                repository.delete(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Stay", "Delete stay failed", e)
            }
        }
    }

    private fun describe(result: StaySaveResult): String? = when (result) {
        StaySaveResult.Saved -> null
        StaySaveResult.BlankPlace -> "Bạn chưa nhập tên nơi ở."
        StaySaveResult.EndNotAfterStart -> "Lúc rời đi phải sau lúc đến."
        is StaySaveResult.Overlaps ->
            "Trùng thời gian với \"${result.existing.placeName}\" (${StayCalendar.describeRange(result.existing)}). Hãy sửa chặng đó hoặc đổi giờ."
    }
}

class StayViewModelFactory(private val repository: StayRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(StayViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return StayViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
