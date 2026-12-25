package com.bolbuddy.core.speech

/**
 * The English dictionary of the voice pack: one "word s o u n d s" line per word, in byte order.
 * It is searched as it is. Turning its 178,000 lines into a map took seconds and tens of megabytes.
 */
internal class WordList(private val bytes: ByteArray) {

    /** The sounds of [word], or `null` if it is not in the dictionary. */
    fun find(word: String): String? {
        val wanted = word.toByteArray()
        var low = 0
        var high = bytes.size
        while (low < high) {
            var start = (low + high) ushr 1
            while (start > low && bytes[start - 1] != LINE_END) start--
            var end = start
            while (end < bytes.size && bytes[end] != LINE_END) end++
            val order = compare(wanted, start, end)
            when {
                order == 0 -> return String(bytes, start + wanted.size, end - start - wanted.size).filter { it > ' ' }
                order < 0 -> high = start
                else -> low = end + 1
            }
        }
        return null
    }

    /** Compares [wanted] with the word at the start of the line from [start] to [end]. */
    private fun compare(wanted: ByteArray, start: Int, end: Int): Int {
        for (i in wanted.indices) {
            val at = start + i
            if (at >= end || bytes[at] == WORD_END) return 1
            val difference = (wanted[i].toInt() and BYTE) - (bytes[at].toInt() and BYTE)
            if (difference != 0) return difference
        }
        return if (start + wanted.size < end && bytes[start + wanted.size] != WORD_END) -1 else 0
    }

    private companion object {
        const val LINE_END = '\n'.code.toByte()
        const val WORD_END = ' '.code.toByte()
        const val BYTE = 0xFF
    }
}
