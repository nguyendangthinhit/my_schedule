package com.example.sync

/**
 * Bảng `notes` của agent lịch giả: so phiên bản đúng như `calendar-agent/migrations/0008_notes.sql` (sync_write_note),
 * và trả trang kéo về theo thứ tự ghi.
 */
class FakeNotesServer(private val fake: FakeCalendarAgentServer) {
    val rows = linkedMapOf<String, Map<String, Any?>>()

    /** Chạy khi server đã xử lý xong một dòng, trước khi câu trả lời về tới máy: chủ gõ tiếp trong lúc gửi. */
    var afterWrite: (row: Map<String, Any?>) -> Unit = {}

    init {
        fake.onPush = { table, row -> if (table == "notes") push(row) else mapOf("id" to row["id"], "status" to "applied") }
        publish()
    }

    private fun push(row: Map<String, Any?>): Map<String, Any?> {
        val id = row["id"] as String
        val stored = rows[id]
        val accepted = stored == null ||
            (time(row["base_updated_at"]) == time(stored["updated_at"]) && time(row["updated_at"])!! > time(stored["updated_at"])!!)
        if (accepted) write(row - "base_updated_at")
        afterWrite(row)
        return if (accepted) mapOf("id" to id, "status" to "applied")
        else mapOf("id" to id, "status" to "stale", "server_row" to stored)
    }

    /** Nơi khác (web) sửa thẳng trên server. */
    fun edit(id: String, updatedAt: Long, change: Map<String, Any?>) =
        write(rows.getValue(id) + change + mapOf("updated_at" to updatedAt))

    fun put(id: String, updatedAt: Long, title: String = "", body: String = "", deletedAt: Long? = null) = write(
        mapOf(
            "id" to id, "title" to title, "body" to body, "label" to null, "is_pinned" to false,
            "created_at" to 1L, "updated_at" to updatedAt, "deleted_at" to deletedAt
        )
    )

    private fun write(row: Map<String, Any?>) {
        rows.remove(row["id"]) // dòng vừa ghi về cuối, như server_updated_at
        rows[row["id"] as String] = row
        publish()
    }

    /** Con trỏ nào cũng nhận lại cả bảng: kéo lại dòng đã có phải vô hại. */
    private fun publish() {
        fake.notesPage = FakeCalendarAgentServer.PullPage(rows.values.toList(), next = "notes-${rows.values.sumOf { time(it["updated_at"])!! }}")
    }

    private fun time(value: Any?) = (value as Number?)?.toLong()
}
