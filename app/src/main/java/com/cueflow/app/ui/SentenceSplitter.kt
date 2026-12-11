package com.cueflow.app.ui

/**
 * Splits a script into readable, punctuation-aware sentence units.
 *
 * 1. Sentence-ending punctuation / blank lines define the primary sentence.
 * 2. If one sentence is still too long, it is split again at commas,
 *    enumeration marks, colons, semicolons or whitespace.
 * 3. Only text without any punctuation is hard-chunked; no characters are lost.
 */
object SentenceSplitter {
    private const val MAX_SENTENCE_CHARS = 96
    private val sentenceBoundary =
        Regex("(?<=[。！？!?；;])|(?<=[.!?])\\s+|\\n+")
    private val clauseBoundary =
        Regex("(?<=[，,、：:；;])|\\s+")

    fun split(text: String): List<String> {
        return text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split(sentenceBoundary)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .flatMap { splitLongSentence(it) }
    }

    private fun splitLongSentence(sentence: String): List<String> {
        if (sentence.length <= MAX_SENTENCE_CHARS) return listOf(sentence)

        val clauses = sentence
            .split(clauseBoundary)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = mutableListOf<String>()
        var current = StringBuilder()

        fun flush() {
            val value = current.toString().trim()
            if (value.isNotEmpty()) chunks += value
            current = StringBuilder()
        }

        for (clause in clauses) {
            if (clause.length > MAX_SENTENCE_CHARS) {
                flush()
                clause.chunked(MAX_SENTENCE_CHARS).forEach { part ->
                    val value = part.trim()
                    if (value.isNotEmpty()) chunks += value
                }
                continue
            }
            if (current.isEmpty()) {
                current.append(clause)
            } else if (current.length + 1 + clause.length <= MAX_SENTENCE_CHARS) {
                if (needsSpace(current.last(), clause.first())) current.append(' ')
                current.append(clause)
            } else {
                flush()
                current.append(clause)
            }
        }
        flush()
        return chunks.ifEmpty { listOf(sentence) }
    }

    private fun needsSpace(left: Char, right: Char): Boolean {
        return (left.isLetterOrDigit() && left.code < 128) &&
            (right.isLetterOrDigit() && right.code < 128)
    }
}
