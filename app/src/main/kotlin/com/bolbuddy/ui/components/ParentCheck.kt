package com.bolbuddy.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.ParentLockGenerator
import com.bolbuddy.ui.theme.BolBuddyColors

/** Does something at once, or first asks a sum that only a grown-up can do. */
fun interface ParentCheck {
    fun ask(what: String, isNeeded: Boolean, action: () -> Unit)
}

/** Shows the sum on the page that calls this. */
@Composable
fun rememberParentCheck(): ParentCheck {
    var waiting by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    waiting?.let { (what, action) ->
        ParentCheckDialog(
            what = what,
            onPassed = {
                waiting = null
                action()
            },
            onDismiss = { waiting = null },
        )
    }
    return remember { ParentCheck { what, isNeeded, action -> if (isNeeded) waiting = what to action else action() } }
}

@Composable
private fun ParentCheckDialog(what: String, onPassed: () -> Unit, onDismiss: () -> Unit) {
    var challenge by remember { mutableStateOf(ParentLockGenerator.generate()) }
    var wasWrong by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_lock), contentDescription = null, tint = BolBuddyColors.PrimaryBlue) },
        title = { Text(stringResource(R.string.check_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.check_text, what), style = MaterialTheme.typography.bodyLarge)
                Text(challenge.prompt, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("parent_sum"))
                if (wasWrong) {
                    Text(
                        text = stringResource(R.string.check_wrong),
                        style = MaterialTheme.typography.bodyLarge,
                        color = BolBuddyColors.RedInk,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    challenge.options.forEach { option ->
                        PickTile(
                            text = "$option",
                            isPicked = false,
                            onPick = {
                                if (option == challenge.correctAnswer) {
                                    onPassed()
                                } else {
                                    // A new sum, or a child finds the answer by trying all three.
                                    wasWrong = true
                                    challenge = ParentLockGenerator.generate()
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("parent_lock_opt_$option"),
                            color = BolBuddyColors.SoftBlueBg,
                            role = Role.Button,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleSmall) }
        },
    )
}
