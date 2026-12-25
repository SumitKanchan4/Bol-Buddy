package com.bolbuddy.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordListTest {

    private val list = WordList("a A\nbook b ˈ ʊ k\nbooks b ˈ ʊ k s\nit's ɪ t s\nzoo z ˈ u".toByteArray())

    @Test
    fun findsEveryWordFromTheFirstToTheLast() {
        assertEquals(listOf("A", "bˈʊk", "bˈʊks", "ɪts", "zˈu"), listOf("a", "book", "books", "it's", "zoo").map(list::find))
    }

    @Test
    fun missesWordsThatAreNotThere() {
        for (word in listOf("", "boo", "bookss", "bo", "aa", "zz", "0", "किताब")) assertNull(word, list.find(word))
        assertNull(WordList(ByteArray(0)).find("a"))
    }
}
