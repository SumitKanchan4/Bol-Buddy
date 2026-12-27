package com.bolbuddy.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.os.Build
import android.os.ParcelFileDescriptor
import com.bolbuddy.core.data.BolBuddyPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File

private const val BACKUP_OFF_MARKER = "backup_off"

/**
 * Lets the parent decide whether the children's work goes into the phone's Google backup, and copies it only when the phone
 * encrypts it with a key that Google does not have.
 * The files it may copy are listed in `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml`.
 *
 * Android runs this without `BolBuddyApplication`, so the setting is read straight from storage.
 */
class StudyBackupAgent : BackupAgent() {

    override fun onFullBackup(data: FullBackupDataOutput) {
        val preferences = runBlocking { BolBuddyPreferences(this@StudyBackupAgent).preferences.first() }
        val transportFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) data.transportFlags else 0
        when (backupContent(preferences.cloudBackupEnabled, transportFlags)) {
            BackupContent.CHILDRENS_WORK -> super.onFullBackup(data)
            BackupContent.NOTHING -> Unit
            BackupContent.EMPTY_FILE -> fullBackupFile(File(filesDir, BACKUP_OFF_MARKER).apply { createNewFile() }, data)
        }
    }

    // Only for the older key-value backup, which this app does not use.
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}

internal enum class BackupContent {
    CHILDRENS_WORK,

    /** Does not overwrite an earlier, encrypted copy. Whether Google keeps it then is up to its service (ADR-036). */
    NOTHING,

    /** Takes the place of the earlier copy, which the parent does not want any more. */
    EMPTY_FILE,
}

/**
 * This decides alone, not the encryption conditions of the XML rules: those stop the whole backup, also the empty file.
 * A direct copy to a new phone is started by the parent and never reaches the cloud, so it is always allowed.
 */
internal fun backupContent(isCloudBackupOn: Boolean, transportFlags: Int): BackupContent = when {
    transportFlags and BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER != 0 -> BackupContent.CHILDRENS_WORK
    !isCloudBackupOn -> BackupContent.EMPTY_FILE
    transportFlags and BackupAgent.FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED != 0 -> BackupContent.CHILDRENS_WORK
    else -> BackupContent.NOTHING
}
