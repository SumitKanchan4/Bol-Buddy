package com.bolbuddy.ui.add

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.theme.BolBuddyColors

/** For a text from a message, or typed from the book. */
@Composable
fun PasteScreen(onRead: (String) -> Unit, onBack: () -> Unit, ttsEngine: TtsEngine? = null) {
    var text by rememberSaveable { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding().imePadding()) {
        PageHeader(
            title = stringResource(R.string.add_paste),
            subtitle = stringResource(R.string.paste_subtitle),
            pageText = stringResource(R.string.paste_read),
            reader = rememberPageReader(ttsEngine),
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.paste_label)) },
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = CardShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp).background(BolBuddyColors.CardSurface, CardShape).testTag("paste_text"),
            )
            if (text.isBlank()) {
                PlainButton(
                    text = stringResource(R.string.paste_button),
                    onClick = { text = clipboard.getText()?.text.orEmpty() },
                    modifier = Modifier.fillMaxWidth().testTag("paste_button"),
                    icon = R.drawable.ic_paste,
                )
            }
            Text(stringResource(R.string.paste_hint), style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
        }
        if (text.isNotBlank()) {
            GoldButton(stringResource(R.string.add_read_it), { onRead(text) }, Modifier.fillMaxWidth().padding(16.dp).testTag("read_text"))
        }
    }
}
