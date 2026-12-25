package com.bolbuddy

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringsTest {

    @Test
    fun `every text has a Hindi version with the same blanks to fill`() {
        assertEquals(blanksByName("values"), blanksByName("values-hi"))
    }

    private fun blanksByName(folder: String): Map<String, Set<String>> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$folder/strings.xml")).documentElement
        return (0 until root.childNodes.length).mapNotNull { root.childNodes.item(it) as? Element }
            .filter { it.getAttribute("translatable") != "false" && it.getAttribute("name") != "app_name" }
            .associate { it.getAttribute("name") to Regex("%\\d\\\$[ds]").findAll(it.textContent).map { m -> m.value }.toSet() }
    }
}
