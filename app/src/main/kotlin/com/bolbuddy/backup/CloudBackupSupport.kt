package com.bolbuddy.backup

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Whether the phone can encrypt its Google backup so that not even Google can read it. */
enum class CloudBackupSupport { READY, NEEDS_SCREEN_LOCK, UNAVAILABLE }

internal fun cloudBackupSupport(sdk: Int, hasScreenLock: Boolean): CloudBackupSupport = when {
    sdk < Build.VERSION_CODES.P -> CloudBackupSupport.UNAVAILABLE
    hasScreenLock -> CloudBackupSupport.READY
    else -> CloudBackupSupport.NEEDS_SCREEN_LOCK
}

/** Looks again whenever the page comes back, because the parent may have set a lock in between. */
@Composable
fun rememberCloudBackupSupport(): CloudBackupSupport {
    val context = LocalContext.current
    fun now() = cloudBackupSupport(Build.VERSION.SDK_INT, context.getSystemService(KeyguardManager::class.java).isDeviceSecure)
    var support by remember { mutableStateOf(now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { support = now() }
    return support
}

/** Opens the phone's page for choosing a PIN, pattern or password. */
fun openScreenLockSettings(context: Context) = try {
    context.startActivity(Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD))
} catch (_: ActivityNotFoundException) {
    context.startActivity(Intent(Settings.ACTION_SETTINGS))
}
