package com.bolbuddy.ui.add

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.theme.BolBuddyColors

/** The ways to bring in a lesson. None of them asks what kind it is: Mithu works that out. */
enum class AddWay(@StringRes val text: Int, @DrawableRes val icon: Int) {
    CAMERA(R.string.add_camera, R.drawable.ic_camera),
    GALLERY(R.string.add_gallery, R.drawable.ic_picture),
    PDF(R.string.add_pdf, R.drawable.ic_pdf),
    SPEAK(R.string.add_speak, R.drawable.ic_mic),
    PASTE(R.string.add_paste, R.drawable.ic_paste),
}

@Composable
fun AddLessonSheet(onDismiss: () -> Unit, onChoose: (AddWay) -> Unit) = AddSheet(
    title = stringResource(R.string.add_title),
    text = stringResource(R.string.add_text),
    choices = AddWay.entries.map { way -> SheetChoice(stringResource(way.text), way.icon, "add_${way.name.lowercase()}") { onChoose(way) } },
    onDismiss = onDismiss,
)

class SheetChoice(val text: String, @DrawableRes val icon: Int, val tag: String, val onChoose: () -> Unit)

/** What an add button can add, as big tiles. The first is the usual one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(title: String, text: String?, choices: List<SheetChoice>, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BolBuddyColors.PageBackground,
        contentColor = BolBuddyColors.NeutralInk,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp).testTag("add_sheet"),
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            if (text != null) Text(text, style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.MutedText)
            choices.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { choice ->
                        val isMain = choice == choices.first()
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                            modifier = Modifier
                                .weight(1f)
                                .raised(
                                    CardShape,
                                    if (isMain) BolBuddyColors.StarGold else BolBuddyColors.CardSurface,
                                    if (isMain) BolBuddyColors.GoldEdge else BolBuddyColors.ButtonEdge,
                                )
                                .clip(CardShape)
                                .clickable(role = Role.Button, onClick = choice.onChoose)
                                .heightIn(min = 112.dp)
                                .padding(12.dp)
                                .testTag(choice.tag),
                        ) {
                            Icon(painterResource(choice.icon), contentDescription = null, modifier = Modifier.size(36.dp))
                            Text(choice.text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
