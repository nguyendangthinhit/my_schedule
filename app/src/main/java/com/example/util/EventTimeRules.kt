package com.example.util

/** Luật giờ của sự kiện. Giờ là chuỗi "HH:mm" nên so sánh chuỗi cũng là so sánh thời gian. */
object EventTimeRules {
    private const val END_OF_DAY = "23:59"

    /**
     * Sự kiện nằm gọn trong một ngày (doc 13): 23:30 + 1 giờ thành 00:30 hôm sau thì cắt về 23:59.
     * Không cắt thì `end_time` nhỏ hơn `start_time` và agent lịch từ chối dòng đó (doc 14 mục 3.1).
     */
    fun endWithinDay(startTime: String?, endTime: String?): String? =
        if (startTime != null && endTime != null && endTime < startTime) END_OF_DAY else endTime
}
