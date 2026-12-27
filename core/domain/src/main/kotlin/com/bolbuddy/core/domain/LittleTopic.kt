package com.bolbuddy.core.domain

/** One picture of a topic with its word. [picture] is the name of the picture file, without its ending. */
data class LittleWord(val english: String, val hindi: String, val picture: String)

/** Pictures that belong together, such as fruits. Never empty. */
data class LittleTopic(val id: String, val english: String, val hindi: String, val words: List<LittleWord>) {
    /** One star for each. */
    val rounds: Int get() = (words.size + LittleLessons.CARDS_IN_ROUND - 1) / LittleLessons.CARDS_IN_ROUND

    fun name(languageTag: String): String = if (languageTag == PoemTextNormalizer.LANG_HINDI) hindi else english

    companion object {
        /**
         * Reads a topic list: topic, English, Hindi and picture with tabs between them. A line without a picture names its
         * topic, and "#" begins a note. Lines and topics that are not complete are left out.
         */
        fun parse(text: String): List<LittleTopic> {
            val lines = text.lines().filterNot { it.startsWith("#") }.map { it.split('\t').map(String::trim) }
                .filter { it.size == COLUMNS && it.take(COLUMNS - 1).none(String::isEmpty) }
            val words = lines.filter { it.last().isNotEmpty() }.groupBy({ it.first() }, { (_, english, hindi, picture) -> LittleWord(english, hindi, picture) })
            return lines.filter { it.last().isEmpty() }.mapNotNull { (id, english, hindi) -> words[id]?.let { LittleTopic(id, english, hindi, it) } }
        }

        private const val COLUMNS = 4
    }
}
