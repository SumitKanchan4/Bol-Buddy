package com.bolbuddy.reminders

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bolbuddy.R

/** Whether the phone allows reminders, and how to ask for it. */
class ReminderPermission(val isAllowed: Boolean, val ask: () -> Unit)

/** Asks with the phone's own question, or opens the phone's settings when it no longer shows that question. */
@Composable
fun rememberReminderPermission(): ReminderPermission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var isAllowed by remember { mutableStateOf(LessonReminders.areAllowed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { isAllowed = LessonReminders.areAllowed(context) }

    fun openPhoneSettings() = context.startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
    )
    fun isRefusedOnce() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activity != null &&
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)

    var wasRefusedOnce by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        isAllowed = LessonReminders.areAllowed(context)
        // Refused without a question being shown: only the phone's settings can change it now.
        if (!granted && !wasRefusedOnce && !isRefusedOnce()) openPhoneSettings()
    }
    return ReminderPermission(isAllowed) {
        when {
            LessonReminders.areAllowed(context) -> isAllowed = true
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                wasRefusedOnce = isRefusedOnce()
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> openPhoneSettings()
        }
    }
}

/** Asked once, the first time the app opens. "For parents" has the switch to change it. */
@Composable
fun ReminderOffer(onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text(stringResource(R.string.reminder_offer), style = MaterialTheme.typography.titleLarge) },
        text = { Text(stringResource(R.string.reminder_offer_text), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            TextButton(onClick = { onAnswer(true) }, modifier = Modifier.testTag("reminder_yes")) {
                Text(stringResource(R.string.reminder_yes), style = MaterialTheme.typography.titleSmall)
            }
        },
        dismissButton = {
            TextButton(onClick = { onAnswer(false) }, modifier = Modifier.testTag("reminder_no")) {
                Text(stringResource(R.string.reminder_no), style = MaterialTheme.typography.titleSmall)
            }
        },
    )
}
