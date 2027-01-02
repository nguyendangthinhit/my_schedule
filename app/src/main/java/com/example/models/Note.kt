package com.example.models

import com.example.data.entities.NoteEntity
import java.security.MessageDigest
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** Phần người dùng sửa được của một ghi chú, như đang hiện trên màn viết. */
data class NoteDraft(
    val title: String = "",
    val body: String = "",
    val label: String? = null,
    val isPinned: Boolean = false
) {
    val isBlank: Boolean get() = title.isBlank() && body.isBlank()

    fun sameText(other: NoteDraft) = title == other.title && body == other.body && label == other.label

    /** Đổi bản nền từ [from] sang [onto] mà giữ những gì người dùng đã sửa so với [from]. */
    fun rebase(from: NoteDraft, onto: NoteDraft) = NoteDraft(
        title = if (title == from.title) onto.title else title,
        body = if (body == from.body) onto.body else body,
        label = if (label == from.label) onto.label else label,
        isPinned = if (isPinned == from.isPinned) onto.isPinned else isPinned
    )
}

fun NoteEntity.toDraft() = NoteDraft(title, body, label, isPinned)

/** Dấu của phần chữ, để so với bản gốc mà không phải giữ thêm một bản chữ. Ghi chú không chứa được ký tự 0. */
fun NoteEntity.textHash(): String = MessageDigest.getInstance("SHA-256")
    .digest("$title\u0000$body\u0000${label.orEmpty()}".toByteArray())
    .joinToString("") { "%02x".format(it) }

/** Luật của ghi chú, chung cho màn hình, Room và đồng bộ (notes-design-web-and-app.md mục 2, 3.3, 4.2). */
object NoteRules {
    const val MAX_TITLE = 200
    const val MAX_BODY = 20_000
    const val MAX_LABEL = 40
    private const val PREVIEW_SOURCE = 400
    private val COPY_TIME = DateTimeFormatter.ofPattern("dd/MM HH:mm")

    /** Số ký tự theo cách server đếm: một emoji là một ký tự. */
    fun length(text: String): Int = text.codePointCount(0, text.length)

    /** Cắt cho đủ [max] ký tự mà không cắt đôi một emoji: server từ chối nửa ký tự. */
    fun limit(text: String, max: Int): String =
        if (text.length <= max || length(text) <= max) text else text.substring(0, text.offsetByCodePoints(0, max))

    /** Nhãn đã có (không phân biệt hoa thường, khoảng trắng hai đầu) thì giữ cách viết cũ; trống là bỏ nhãn. */
    fun cleanLabel(raw: String, existing: List<String>): String? {
        val label = limit(raw.trim(), MAX_LABEL).trim()
        if (label.isEmpty()) return null
        return existing.firstOrNull { labelKey(it) == labelKey(label) } ?: label
    }

    fun labelKey(label: String): String = Normalizer.normalize(label, Normalizer.Form.NFC).trim().lowercase()

    /** Các nhãn đang dùng, mỗi nhãn một lần, theo bảng chữ cái. */
    fun labelsOf(notes: List<NoteEntity>): List<String> =
        notes.mapNotNull { it.label }.distinctBy(::labelKey).sortedBy { StayCalendar.withoutMarks(it) }

    /** Không có tiêu đề thì lấy dòng đầu có chữ của nội dung. */
    fun headline(note: NoteEntity): String =
        note.title.trim().ifEmpty { limit(firstLine(note.body), MAX_TITLE) }

    /** Phần nội dung hiện dưới tiêu đề trong danh sách, gộp thành một đoạn ngắn. */
    fun preview(note: NoteEntity): String {
        val rest = if (note.title.isBlank()) note.body.trimStart().substringAfter('\n', "") else note.body
        return limit(rest.trimStart(), PREVIEW_SOURCE).replace(Regex("\\s+"), " ").trim()
    }

    private fun firstLine(body: String): String = body.trimStart().substringBefore('\n').trim()

    /** Chữ dùng để tìm: chữ thường, không dấu. */
    fun searchText(note: NoteEntity): String =
        StayCalendar.withoutMarks("${note.title}\n${note.body}\n${note.label.orEmpty()}")

    fun searchKey(query: String): String = StayCalendar.withoutMarks(query.trim())

    /** Tiêu đề của bản trùng, vẫn đủ trong giới hạn: "Ý tưởng (bản trùng 02/01 16:10)". */
    fun copyTitle(title: String, at: LocalDateTime): String {
        val suffix = " (bản trùng ${COPY_TIME.format(at)})"
        return (limit(title, MAX_TITLE - suffix.length).trimEnd() + suffix).trimStart()
    }

    /**
     * Mã của bản trùng tách ra từ đúng một phiên bản của một ghi chú. Tính được lại từ ghi chú gốc, nên màn viết đang mở
     * tự tìm ra bản trùng mà lượt đồng bộ vừa tách, kể cả khi app vừa bị tắt giữa chừng.
     */
    fun copyId(noteId: String, updatedAt: Long): String =
        UUID.nameUUIDFromBytes("note-copy:$noteId:$updatedAt".toByteArray()).toString()
}
