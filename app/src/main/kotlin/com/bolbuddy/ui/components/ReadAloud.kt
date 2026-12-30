package com.bolbuddy.ui.components

import android.icu.text.ListFormatter
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bolbuddy.R
import com.bolbuddy.core.domain.SpokenMistakeCue
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.theme.BolBuddyColors
import java.util.Locale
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

    /** Which of the things to say he is saying now, or `null` when he is quiet or cannot speak. */
    var place by mutableStateOf<Int?>(null)
        private set

    fun toggle(text: String) = toggle(listOf(SpokenMistakeCue(text, languageTag)))

    /** Says one thing after the other, each in its own language. */
    fun toggle(cues: List<SpokenMistakeCue>) {
        if (words != null) {
            stop()
            return
        }
        words = cues.firstOrNull()?.speechText
        job = scope.launch {
            for ((index, cue) in cues.withIndex()) {
                if (ttsEngine?.checkAvailability(cue.languageTag) != TtsVoiceAvailability.READY) {
                    place = null
                    words = noVoiceMessage // stays on screen until the button is pressed again
                    return@launch
                }
                words = cue.speechText
                place = index
                ttsEngine.speak(cue.speechText, cue.languageTag)
            }
            words = null
            place = null
        }
    }

    /**
     * Says [cue] and returns once it is said, or at once when there is no voice: [words] then tells why.
     * It speaks in the caller's coroutine, so cancelling that stops him.
     */
    suspend fun say(cue: SpokenMistakeCue) {
        stop()
        if (ttsEngine?.checkAvailability(cue.languageTag) != TtsVoiceAvailability.READY) {
            words = noVoiceMessage
            return
        }
        words = cue.speechText
        place = 0
        try {
            ttsEngine.speak(cue.speechText, cue.languageTag)
        } finally {
            words = null
            place = null
        }
    }

    suspend fun prepare(text: String) = prepare(listOf(SpokenMistakeCue(text, languageTag)))

    /** Makes the sound ahead, so that it starts at once later. */
    suspend fun prepare(cues: List<SpokenMistakeCue>) = cues.forEach { ttsEngine?.prepare(it.speechText, it.languageTag) }

    fun stop() {
        job?.cancel()
        words = null
        place = null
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

/** The parent's choice "Read every page aloud". */
val LocalReadPagesAloud = staticCompositionLocalOf { false }

/** Reads [cues] once when [isReady], if the parent wants every page read. Coming back to the page keeps quiet. */
@Composable
fun ReadWhenOpened(reader: PageReader, cues: List<SpokenMistakeCue>, isReady: Boolean = true) {
    var wasRead by rememberSaveable { mutableStateOf(false) }
    if (!LocalReadPagesAloud.current) return
    LaunchedEffect(reader, isReady) {
        if (isReady && !wasRead) {
            wasRead = true
            reader.stop()
            reader.toggle(cues)
        }
    }
}

/**
 * The round speaker at the top of every page, for children and parents who cannot read it.
 * It waits while [pageText] is `null`, so that a page still loading is never read out as empty.
 */
@Composable
fun ReadAloudButton(reader: PageReader, pageText: String?, modifier: Modifier = Modifier) {
    if (pageText == null) return
    LaunchedEffect(reader, pageText) { reader.prepare(pageText) }
    ReadWhenOpened(reader, listOf(SpokenMistakeCue(pageText, stringResource(R.string.speech_language))))
    RoundButton(
        icon = R.drawable.ic_speak,
        description = stringResource(if (reader.words == null) R.string.read_aloud else R.string.read_aloud_stop),
        onClick = { reader.toggle(pageText) },
        modifier = modifier.testTag("read_aloud_button"),
    )
}

/**
 * The top of a page: back, the title, the speaker, and what Mithu says under them.
 * [modifier] paints the background, which reaches up behind the clock and battery.
 */
@Composable
fun PageHeader(
    title: String,
    subtitle: String?,
    pageText: String?,
    reader: PageReader,
    /** `null` on a page of the bottom bar. */
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    menu: @Composable () -> Unit = {},
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) RoundButton(R.drawable.ic_back, stringResource(R.string.page_back), onBack, Modifier.testTag("page_back"))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = color,
                    modifier = Modifier.semantics { heading() }.testTag("page_title"),
                )
                if (subtitle != null) Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = color)
            }
            menu()
            ReadAloudButton(reader, pageText)
        }
        MithuSays(reader.words)
    }
}

/** Mithu's words, shown while he speaks them. */
/** The shape of Mithu's speech bubble, its low corner by his beak. */
val SpeechBubbleShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)

/** Mithu, as [face], beside a gold speech bubble: the words in it are his. */
@Composable
fun MithuBubble(@DrawableRes face: Int, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier.fillMaxWidth()) {
        Image(painterResource(face), contentDescription = null, modifier = Modifier.size(MithuWidth, MithuHeight))
        Box(Modifier.weight(1f).padding(bottom = BubbleLift)) {
            // The tail points at Mithu, so the words are his.
            Box(
                Modifier.align(Alignment.BottomStart).offset(x = (-7).dp, y = (-12).dp).size(16.dp).rotate(45f)
                    .background(BolBuddyColors.StarGold, RoundedCornerShape(3.dp)),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().raised(SpeechBubbleShape, BolBuddyColors.StarGold, BolBuddyColors.GoldEdge)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                content = content,
            )
        }
    }
}

private val MithuWidth = 66.dp
private val MithuHeight = 79.dp

/** The bubble sits a little higher than Mithu's feet, beside his beak. */
private val BubbleLift = 18.dp

@Composable
fun MithuSays(words: String?, modifier: Modifier = Modifier) {
    if (words == null) return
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

@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

/** "English, the table of 7 and Hindi", in the language of the app. */
@Composable
fun spokenList(items: List<String>): String = ListFormatter.getInstance(currentLocale()).format(items)
