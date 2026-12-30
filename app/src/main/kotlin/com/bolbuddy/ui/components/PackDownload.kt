package com.bolbuddy.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bolbuddy.R
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ui.theme.BolBuddyColors

/** Fetching something once that then works without internet: the button, how far it is, and what went wrong. */
@Composable
fun PackDownload(status: ModelPackStatus, hasFailed: Boolean, name: String, onDownload: () -> Unit, onCancel: () -> Unit) {
    when (status) {
        is ModelPackStatus.Ready -> Unit
        is ModelPackStatus.Downloading -> {
            Text(stringResource(R.string.download_running, status.megabytesDownloaded, status.megabytesTotal), style = MaterialTheme.typography.bodyLarge)
            LinearProgressIndicator(progress = { status.progress }, modifier = Modifier.fillMaxWidth())
            PlainButton(stringResource(R.string.download_stop), onCancel, Modifier.fillMaxWidth().testTag("cancel_$name"))
        }
        ModelPackStatus.Verifying, ModelPackStatus.Extracting ->
            Text(stringResource(R.string.download_checking), style = MaterialTheme.typography.bodyLarge)
        ModelPackStatus.NotInstalled, is ModelPackStatus.Failed -> {
            if (hasFailed || status is ModelPackStatus.Failed) {
                Text(stringResource(R.string.download_failed), style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.RedInk)
            }
            GoldButton(stringResource(R.string.download_start), onDownload, Modifier.fillMaxWidth().testTag("download_$name"))
        }
    }
}
