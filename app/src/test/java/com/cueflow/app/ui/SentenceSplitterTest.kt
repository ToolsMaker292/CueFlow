package com.cueflow.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceSplitterTest {
    @Test
    fun splitsChineseSentences() {
        val result = SentenceSplitter.split("第一句。第二句！第三句？")
        assertEquals(listOf("第一句。", "第二句！", "第三句？"), result)
    }

    @Test
    fun splitsEnglishSentencesAndParagraphs() {
        val result = SentenceSplitter.split("First line. Second line!\n\nThird paragraph.")
        assertEquals(listOf("First line.", "Second line!", "Third paragraph."), result)
    }

    @Test
    fun ignoresBlankParagraphs() {
        assertTrue(SentenceSplitter.split("\n\n  \n").isEmpty())
    }

    @Test
    fun keepsShortDialogueTogether() {
        assertEquals(listOf("你好。", "再见。"), SentenceSplitter.split("你好。\n再见。"))
    }

    @Test
    fun longSentenceIsSplitAtPunctuationWithoutLosingText() {
        val text = "开头，" + "内容".repeat(80) + "，结尾。"
        val parts = SentenceSplitter.split(text)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.length <= 96 })
        assertEquals(text, parts.joinToString(""))
    }

    @Test
    fun unpunctuatedLongTextIsChunkedWithoutLosingText() {
        val text = "字".repeat(250)
        val parts = SentenceSplitter.split(text)
        assertTrue(parts.size >= 3)
        assertTrue(parts.all { it.length <= 96 })
        assertEquals(text, parts.joinToString(""))
    }
}
