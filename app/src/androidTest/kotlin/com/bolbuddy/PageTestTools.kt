package com.bolbuddy

import android.content.res.Configuration
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.theme.BolBuddyTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import java.util.Locale

/** What the app looks like after the parent picks हिंदी, without restarting the test's own activity. */
@Composable
internal fun InHindi(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val hindi = remember {
        context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale("hi")) })
    }
    CompositionLocalProvider(
        LocalActivityResultRegistryOwner provides LocalActivityResultRegistryOwner.current!!, // found through the context otherwise
        LocalContext provides hindi,
        LocalConfiguration provides hindi.resources.configuration,
    ) {
        BolBuddyTheme(content = content)
    }
}

/** Stands in for the speech engine and remembers what it was asked to say. */
internal class FakeVoice(private val availability: TtsVoiceAvailability) : TtsEngine {
    val spoken = mutableListOf<String>()
    var language = ""
    var wasCancelled = false

    override suspend fun checkAvailability(languageTag: String) = availability

    override suspend fun speak(text: String, languageTag: String) {
        spoken += text
        language = languageTag
        try {
            awaitCancellation()
        } finally {
            wasCancelled = true
        }
    }

    override fun stop() = Unit
    override fun release() = Unit
}

/** Stands in for the microphone: [hear] is what the child said. */
internal class FakeEar : AsrEngine {
    override val events = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 8)
    override suspend fun startListening(config: AsrConfig) = events.emit(AsrEvent.Ready)
    override suspend fun stopListening() = events.emit(AsrEvent.Stopped)
    override fun release() = Unit
    fun hear(words: String) = events.tryEmit(AsrEvent.FinalText(words))
}
