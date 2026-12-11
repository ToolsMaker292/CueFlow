package com.cueflow.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceAlignerTest {
    private val sentences = listOf(
        "今天天气很好。",
        "明天我们去公园。",
        "后天在家休息。",
    )

    @Test
    fun followsForwardReading() {
        val aligner = SentenceAligner(sentences)
        assertEquals(0, aligner.update("今天天气很好"))
        assertEquals(1, aligner.update("明天我们去公园"))
        assertEquals(2, aligner.update("后天在家休息"))
    }

    @Test
    fun handlesReReadAndSkip() {
        val aligner = SentenceAligner(sentences)
        aligner.update("明天我们去公园")
        assertEquals(1, aligner.currentIndex)
        assertEquals(0, aligner.update("今天天气很好"))
        assertEquals(0, aligner.currentIndex)
        assertEquals(2, aligner.update("后天在家休息"))
        assertEquals(2, aligner.currentIndex)
    }

    @Test
    fun ignoresAdLibSpeech() {
        val aligner = SentenceAligner(sentences)
        assertEquals(0, aligner.update("嗯这个那个随便说两句"))
        assertEquals(0, aligner.currentIndex)
    }

    @Test
    fun normalizesPunctuationAndSpaces() {
        val aligner = SentenceAligner(sentences)
        assertEquals(1, aligner.update("明天， 我们去公园！"))
        assertEquals(1, aligner.currentIndex)
    }
}
