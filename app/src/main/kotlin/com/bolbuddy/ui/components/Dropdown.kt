package com.bolbuddy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.ui.theme.BolBuddyColors

/** One choice from a list of any length. [label] says what is chosen, for someone who cannot see the page. */
@Composable
fun <T> Dropdown(
    label: String,
    chosen: T,
    options: List<T>,
    name: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = BolBuddyColors.CardSurface,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        DownButton(name(chosen), onClick = { isOpen = true }, label = label, color = color)
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = { isOpen = false },
            shape = CardShape,
            containerColor = BolBuddyColors.CardSurface,
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(name(option), style = MaterialTheme.typography.titleSmall, color = BolBuddyColors.NeutralInk) },
                    onClick = {
                        isOpen = false
                        onChoose(option)
                    },
                    modifier = Modifier.heightIn(min = 48.dp).background(if (option == chosen) BolBuddyColors.SoftBlueBg else Color.Transparent),
                )
            }
        }
    }
}

/** Shows what is chosen now and opens something to change it. */
@Composable
fun DownButton(
    text: String,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    color: Color = BolBuddyColors.CardSurface,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(color)
            .clickable(role = Role.DropdownList, onClick = onClick)
            .semantics { contentDescription = "$label: $text" }
            .heightIn(min = 54.dp)
            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = BolBuddyColors.NeutralInk,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(painterResource(R.drawable.ic_down), contentDescription = null, tint = BolBuddyColors.NeutralInk)
    }
}

class MenuChoice(val text: String, val tag: String, val onChoose: () -> Unit)

/** The three dots at the top of a page: what is needed so seldom that it has no button. */
@Composable
fun MenuButton(description: String, tag: String, choices: List<MenuChoice>) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        RoundButton(R.drawable.ic_more, description, onClick = { isOpen = true }, modifier = Modifier.testTag(tag))
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = { isOpen = false },
            shape = CardShape,
            containerColor = BolBuddyColors.CardSurface,
        ) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choice.text, style = MaterialTheme.typography.titleSmall, color = BolBuddyColors.NeutralInk) },
                    onClick = {
                        isOpen = false
                        choice.onChoose()
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag(choice.tag),
                )
            }
        }
    }
}
