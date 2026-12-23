package com.bolbuddy.backup

import android.app.backup.BackupAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StudyBackupTest {

    @Test
    fun `the cloud gets the children's work only when the parent turned backup on`() {
        assertFalse(copiesChildrensWork(isCloudBackupOn = false, transportFlags = 0))
        assertFalse(copiesChildrensWork(false, BackupAgent.FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED))
        assertTrue(copiesChildrensWork(isCloudBackupOn = true, transportFlags = 0))
    }

    @Test
    fun `a direct copy to a new phone always takes the children's work`() {
        assertTrue(copiesChildrensWork(false, BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER))
    }

    @Test
    fun `every Android version copies only the children's work and the settings`() {
        val expected = setOf("database:bolbuddy.db", "database:bolbuddy.db-wal", "database:bolbuddy.db-journal", "file:datastore")
        assertEquals(expected, includes("backup_rules.xml", "full-backup-content"))
        assertEquals(expected, includes("data_extraction_rules.xml", "cloud-backup"))
        assertEquals(expected, includes("data_extraction_rules.xml", "device-transfer"))
    }

    private fun includes(fileName: String, section: String): Set<String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$fileName"))
        val rules = (document.getElementsByTagName(section).item(0) as Element).getElementsByTagName("include")
        return (0 until rules.length).map { rules.item(it) as Element }
            .map { "${it.getAttribute("domain")}:${it.getAttribute("path")}" }.toSet()
    }
}
