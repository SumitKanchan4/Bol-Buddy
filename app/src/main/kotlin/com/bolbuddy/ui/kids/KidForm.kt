package com.bolbuddy.ui.kids

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PickTile
import com.bolbuddy.ui.home.classNumber
import com.bolbuddy.ui.home.classTitle
import com.bolbuddy.ui.theme.BolBuddyColors

private const val MAX_NAME_LENGTH = 30

/** Name and class of a new child, or of [kid] to change them. Nothing more is asked: the app needs no more. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KidForm(
    onSave: (name: String, classLabel: String) -> Unit,
    onIncomplete: () -> Unit,
    modifier: Modifier = Modifier,
    kid: KidProfileEntity? = null,
) {
    var name by rememberSaveable { mutableStateOf(kid?.name.orEmpty()) }
    var classLabel by rememberSaveable { mutableStateOf(kid?.activeClass) }
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(MAX_NAME_LENGTH) },
            label = { Text(stringResource(R.string.kid_name)) },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().background(BolBuddyColors.CardSurface).testTag("kid_name"),
        )
        Text(stringResource(R.string.label_class), style = MaterialTheme.typography.bodyLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.selectableGroup(),
        ) {
            ClassCatalog.ALL_CLASSES.forEach { label ->
                val spoken = classTitle(label)
                PickTile(
                    text = classNumber(label),
                    isPicked = label == classLabel,
                    onPick = { classLabel = label },
                    modifier = Modifier.widthIn(min = 48.dp).semantics { contentDescription = spoken }.testTag("kid_class_$label"),
                    color = BolBuddyColors.SoftBlueBg,
                )
            }
        }
        if (kid != null && classLabel != kid.activeClass) {
            Text(
                text = stringResource(R.string.kid_old_books, classTitle(kid.activeClass)),
                style = MaterialTheme.typography.bodyLarge,
                color = BolBuddyColors.MutedText,
            )
        }
        GoldButton(
            text = stringResource(R.string.kid_save),
            onClick = { classLabel?.takeIf { name.isNotBlank() }?.let { onSave(name, it) } ?: onIncomplete() },
            modifier = Modifier.fillMaxWidth().testTag("kid_save"),
        )
    }
}
