package com.cueflow.app.ui

import java.text.Normalizer
import java.util.Locale

/**
 * Matches the tail of streaming ASR text to the closest script sentence.
 *
 * It is deliberately not a full NLP model: character bigrams/trigrams are
 * enough to follow normal reading, recover from a re-read, and jump forward
 * when the reader skips a sentence. Unrelated speech keeps the current line.
 */
class SentenceAligner(sentences: List<String>) {
    private val sentences = sentences.map(::normalize)
    private val bigrams = this.sentences.map(::bigrams)
    private val trigrams = this.sentences.map(::trigrams)
    private val prefixes = this.sentences.map { it.take(4) }

    var currentIndex: Int = 0
        private set

    fun update(recognized: String): Int {
        val text = normalize(recognized)
        if (text.length < 2 || sentences.isEmpty()) return currentIndex
        val tail = text.takeLast(TAIL_CHARS)
        val tailBigrams = bigrams(tail)
        val tailTrigrams = trigrams(tail)

        var bestIndex = currentIndex
        var bestScore = 0
        var currentScore = 0

        for (index in sentences.indices) {
            val sentence = sentences[index]
            val bi = tailBigrams.count { it in bigrams[index] }
            val tri = tailTrigrams.count { it in trigrams[index] }
            val prefix = if (
                prefixes[index].isNotEmpty() &&
                tail.length >= 2 &&
                prefixes[index].take(2) in tail
            ) {
                2
            } else {
                0
            }
            val shortExact = if (sentence.length <= 4 && sentence in tail) 3 else 0
            val score = bi + tri * 2 + prefix + shortExact
            if (index == currentIndex) currentScore = score
            if (
                score > bestScore ||
                (score == bestScore && score > 0 && index == currentIndex)
            ) {
                bestScore = score
                bestIndex = index
            }
        }

        if (bestScore < 2) return currentIndex
        if (bestIndex == currentIndex) return currentIndex

        // A jump/re-read needs a slightly stronger signal than staying put.
        val required = if (currentScore == 0) 2 else 3
        if (bestScore < required) return currentIndex
        currentIndex = bestIndex
        return currentIndex
    }

    fun jumpTo(index: Int): Int {
        currentIndex = index.coerceIn(0, (sentences.size - 1).coerceAtLeast(0))
        return currentIndex
    }

    fun reset() {
        currentIndex = 0
    }

    private fun normalize(value: String): String {
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .filter { it.isLetterOrDigit() }
    }

    private fun bigrams(value: String): Set<String> {
        if (value.length < 2) return emptySet()
        return (0 until value.length - 1)
            .map { value.substring(it, it + 2) }
            .toSet()
    }

    private fun trigrams(value: String): Set<String> {
        if (value.length < 3) return emptySet()
        return (0 until value.length - 2)
            .map { value.substring(it, it + 3) }
            .toSet()
    }

    private companion object {
        const val TAIL_CHARS = 24
    }
}
