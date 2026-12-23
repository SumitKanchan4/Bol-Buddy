package com.bolbuddy.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bolbuddy.R
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Reads one page aloud. A second press, leaving the page or leaving the app stops it. */
@Stable
class PageReader(
    private val ttsEngine: TtsEngine?,
    private val scope: CoroutineScope,
    private val languageTag: String,
    private val noVoiceMessage: String,
) {
    private var job: Job? = null

    /** What Mithu is saying now, or `null` when he is quiet. */
    var words by mutableStateOf<String?>(null)
        private set

    fun toggle(text: String) {
        if (words != null) {
            stop()
            return
        }
        words = text
        job = scope.launch {
            if (ttsEngine?.checkAvailability(languageTag) == TtsVoiceAvailability.READY) {
                ttsEngine.speak(text, languageTag)
                words = null
            } else {
                words = noVoiceMessage // stays on screen until the button is pressed again
            }
        }
    }

    fun stop() {
        job?.cancel()
        words = null
    }
}

@Composable
fun rememberPageReader(ttsEngine: TtsEngine?): PageReader {
    val scope = rememberCoroutineScope()
    val languageTag = stringResource(R.string.speech_language)
    val noVoiceMessage = stringResource(R.string.read_aloud_no_voice)
    val reader = remember(ttsEngine, languageTag) { PageReader(ttsEngine, scope, languageTag, noVoiceMessage) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { reader.stop() }
    return reader
}

/** The round speaker at the top of every page, for children and parents who cannot read it. */
@Composable
fun ReadAloudButton(reader: PageReader, pageText: String, modifier: Modifier = Modifier) {
    Surface(
        onClick = { reader.toggle(pageText) },
        shape = CircleShape,
        color = BolBuddyColors.CardSurface,
        contentColor = BolBuddyColors.NeutralInk,
        modifier = modifier.testTag("read_aloud_button"),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_speak),
            contentDescription = stringResource(if (reader.words == null) R.string.read_aloud else R.string.read_aloud_stop),
            modifier = Modifier.padding(12.dp),
        )
    }
}

/** Mithu's words, shown while he speaks them. */
@Composable
fun MithuSays(reader: PageReader, modifier: Modifier = Modifier) {
    val words = reader.words ?: return
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(BolBuddyColors.StarGold, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("mithu_says"),
    ) {
        Image(painterResource(R.drawable.mithu_talk), contentDescription = null, modifier = Modifier.size(38.dp, 46.dp))
        Text(
            text = words,
            style = MaterialTheme.typography.bodyLarge,
            color = BolBuddyColors.NeutralInk,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
