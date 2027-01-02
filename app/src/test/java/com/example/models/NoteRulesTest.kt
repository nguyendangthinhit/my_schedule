package com.example.models

import com.example.data.entities.NoteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class NoteRulesTest {
    private val at = LocalDateTime.of(2027, 1, 2, 16, 10)
    private fun note(title: String = "", body: String = "", label: String? = null) =
        NoteEntity(id = "$title$body", title = title, body = body, label = label, createdAt = 1, updatedAt = 1)

    @Test
    fun `search ignores case and Vietnamese marks`() {
        val text = NoteRules.searchText(note("Ý tưởng video", "Mở ĐẦU bằng câu hỏi", "Kênh MXH"))
        listOf("y tuong", "Ý TƯỞNG", "mo dau", "kenh mxh", " video ").forEach {
            assertTrue(it, NoteRules.searchKey(it) in text)
        }
        assertFalse(NoteRules.searchKey("sách") in text)
    }

    @Test
    fun `labels are the same when only case and outer spaces differ`() {
        assertEquals("Dự án", NoteRules.cleanLabel("  dự ÁN ", listOf("Dự án")))
        assertEquals("Mới", NoteRules.cleanLabel(" Mới ", listOf("Dự án")))
        assertNull(NoteRules.cleanLabel("   ", emptyList()))
        assertEquals(40, NoteRules.cleanLabel("a".repeat(60), emptyList())!!.length)
        assertEquals(listOf("Dự án", "Sách"), NoteRules.labelsOf(listOf(note("1", label = "Sách"), note("2", label = "Dự án"), note("3", label = "dự án"), note("4"))))
    }

    @Test
    fun `a note without a title shows its first line, and the rest below`() {
        val note = note(body = "\n  Gọi thầy\nnộp   báo cáo\n\nmua sách")
        assertEquals("Gọi thầy", NoteRules.headline(note))
        assertEquals("nộp báo cáo mua sách", NoteRules.preview(note))
        assertEquals("Gọi thầy nộp báo cáo", NoteRules.preview(note("Việc", "Gọi thầy\nnộp báo cáo")))
    }

    @Test
    fun `copy title says when, and still fits`() {
        assertEquals("Ý tưởng (bản trùng 02/01 16:10)", NoteRules.copyTitle("Ý tưởng", at))
        assertEquals("(bản trùng 02/01 16:10)", NoteRules.copyTitle("", at))
        val long = NoteRules.copyTitle("😀".repeat(200), at)
        assertEquals(200, NoteRules.length(long))
        assertTrue(long.endsWith("😀 (bản trùng 02/01 16:10)"))
    }

    @Test
    fun `limits count an emoji once and never cut it in half`() {
        assertEquals("😀😀", NoteRules.limit("😀😀", 2))
        assertEquals("😀😀", NoteRules.limit("😀😀😀", 2))
    }

    @Test
    fun `a copy id belongs to one version of one note`() {
        assertEquals(NoteRules.copyId("n1", 5), NoteRules.copyId("n1", 5))
        assertNotEquals(NoteRules.copyId("n1", 5), NoteRules.copyId("n1", 6))
        assertNotEquals(NoteRules.copyId("n1", 5), NoteRules.copyId("n2", 5))
    }
}
