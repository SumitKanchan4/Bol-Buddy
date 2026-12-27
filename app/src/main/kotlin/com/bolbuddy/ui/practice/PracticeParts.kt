package com.bolbuddy.ui.practice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bolbuddy.R
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.MithuSays
import com.bolbuddy.ui.components.PackDownload
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.components.StatusBarIcons
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlinx.coroutines.delay

/** For one practice. */
const val MOST_STARS = 3

internal val MicSize = 104.dp
private const val DARK_BELOW = 0.4f
private const val MISS_SHOWN_MS = 650L
private const val RING_MS = 1_100
private const val RING_GROWTH = 0.7f
private const val LOUDNESS_GROWTH = 0.12f
private val CardShape = RoundedCornerShape(16.dp)

/** Whether the app may listen, and how to ask for it. */
class MicrophoneAccess(val isAllowed: Boolean, val ask: () -> Unit)

/**
 * Asks for the microphone when a practice page opens, stops listening when the page is hidden or left,
 * and keeps the screen on, because a child who is speaking does not touch it.
 */
@Composable
fun rememberMicrophoneAccess(askAtOnce: Boolean, allowedOverride: Boolean?, onPause: () -> Unit): MicrophoneAccess {
    val context = LocalContext.current
    var isAllowed by remember {
        mutableStateOf(
            allowedOverride
                ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED),
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed = it }
    LaunchedEffect(Unit) { if (!isAllowed && askAtOnce) launcher.launch(Manifest.permission.RECORD_AUDIO) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onPause() }
    KeepScreenOn()
    DisposableEffect(Unit) { onDispose { onPause() } }
    return MicrophoneAccess(isAllowed) { launcher.launch(Manifest.permission.RECORD_AUDIO) }
}

/** While a child speaks or listens, nobody touches the screen. */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** The frame of every practice page: stop, how far the child is, and the speaker on top; the microphone or the buttons below. */
@Composable
fun PracticePage(
    title: String,
    /** From 0 to 1. */
    progress: Float,
    background: Color,
    onStop: () -> Unit,
    onRepeat: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** What Mithu is saying now. */
    words: String? = null,
    /** Where the content sits when it does not fill the page. */
    contentAlignment: Alignment.Vertical = Alignment.Top,
    bottom: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onStop)
    val color by animateColorAsState(background, label = "practiceBackground")
    val isDark = background.luminance() < DARK_BELOW
    StatusBarIcons(isLight = isDark)
    val shownProgress by animateFloatAsState(progress, label = "practiceProgress")
    CompositionLocalProvider(LocalContentColor provides if (isDark) Color.White else BolBuddyColors.NeutralInk) {
        Column(modifier = modifier.fillMaxSize().background(color).statusBarsPadding().navigationBarsPadding()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(R.drawable.ic_close, stringResource(R.string.practice_stop), onStop, Modifier.testTag("practice_stop"))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() }.testTag("practice_title"),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(LocalContentColor.current.copy(alpha = 0.16f)),
                        ) {
                            Box(Modifier.fillMaxWidth(shownProgress).fillMaxHeight().clip(CircleShape).background(BolBuddyColors.StarGold))
                        }
                    }
                    if (onRepeat != null) {
                        RoundButton(R.drawable.ic_speak, stringResource(R.string.practice_repeat), onRepeat, Modifier.testTag("practice_repeat"))
                    }
                }
                MithuSays(words)
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp, contentAlignment),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
                content = content,
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
                content = bottom,
            )
        }
    }
}

/** Mithu, the big microphone, and what to do now. [loudness] from 0 to 1 shows that the child is heard. */
@Composable
fun MicRow(isListening: Boolean, loudness: Float, tip: String, onTap: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            Image(painterResource(R.drawable.mithu_sit), contentDescription = null, modifier = Modifier.size(width = 84.dp, height = 101.dp))
        }
        MicButton(isListening, loudness, onTap)
        Text(
            text = tip,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("mic_tip"),
        )
    }
}

/** The big microphone alone. */
@Composable
fun MicButton(isListening: Boolean, loudness: Float, onTap: () -> Unit) {
    Box(contentAlignment = Alignment.Center) {
        if (isListening) ListeningRing()
        val scale by animateFloatAsState(if (isListening) 1f + loudness * LOUDNESS_GROWTH else 1f, label = "loudness")
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(MicSize)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .raised(CircleShape, BolBuddyColors.StarGold, BolBuddyColors.GoldEdge, depth = 6.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onTap)
                .testTag("mic_button"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_mic),
                contentDescription = stringResource(if (isListening) R.string.practice_mic_done else R.string.practice_mic_start),
                tint = BolBuddyColors.NeutralInk,
                modifier = Modifier.size(48.dp),
            )
        }
    }
}

@Composable
private fun ListeningRing() {
    val time by rememberInfiniteTransition(label = "ring").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(RING_MS, easing = LinearEasing)),
        label = "ring",
    )
    Box(
        modifier = Modifier
            .size(MicSize)
            .graphicsLayer {
                scaleX = 1f + time * RING_GROWTH
                scaleY = scaleX
                alpha = 0.55f * (1f - time)
            }
            .border(5.dp, BolBuddyColors.StarGold, CircleShape),
    )
}

/** True for a moment after each new miss. The phone buzzes too, when that is switched on. */
@Composable
fun rememberJustMissed(missCount: Int, hapticsEnabled: Boolean): Boolean {
    val haptics = LocalHapticFeedback.current
    var hasJustMissed by remember { mutableStateOf(false) }
    LaunchedEffect(missCount) {
        if (missCount == 0) return@LaunchedEffect
        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        hasJustMissed = true
        delay(MISS_SHOWN_MS)
        hasJustMissed = false
    }
    return hasJustMissed
}

/** On a small phone not every line fits: the one that matters now is scrolled into sight. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.keptInSight(isCurrent: Boolean): Modifier {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(isCurrent) { if (isCurrent) requester.bringIntoView() }
    return bringIntoViewRequester(requester)
}

/** The tick or cross beside one line of a list. */
@Composable
fun LineMark(isRight: Boolean) {
    val isOnSlate = LocalContentColor.current == Color.White
    Icon(
        painter = painterResource(if (isRight) R.drawable.ic_tick else R.drawable.ic_close),
        contentDescription = stringResource(if (isRight) R.string.practice_right else R.string.practice_wrong),
        tint = when {
            isRight -> if (isOnSlate) BolBuddyColors.ChalkGreen else BolBuddyColors.GreenInk
            else -> if (isOnSlate) BolBuddyColors.ChalkRed else BolBuddyColors.RedInk
        },
        modifier = Modifier.size(24.dp),
    )
}

/** After an answer: try the same one again, or go on. */
@Composable
fun AnswerButtons(
    nextText: String,
    onSayAgain: () -> Unit,
    onNext: () -> Unit,
    againText: String = stringResource(R.string.practice_say_again),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PlainButton(
            text = againText,
            onClick = onSayAgain,
            modifier = Modifier.weight(1f).testTag("say_again_button"),
            icon = R.drawable.ic_again,
        )
        GoldButton(nextText, onNext, Modifier.weight(1.3f).testTag("next_button"))
    }
}

/** A way out of a question, written small so that it does not compete with the microphone. */
@Composable
fun TextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
    val color = if (LocalContentColor.current == Color.White) Color.White else BolBuddyColors.PrimaryBlue
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .height(48.dp)
            .padding(horizontal = 6.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** Shown in place of the question while the app may not listen. */
@Composable
fun MicrophoneNeeded(onAllow: () -> Unit) {
    NoticeCard(stringResource(R.string.mic_needed_title), stringResource(R.string.mic_needed_text)) {
        GoldButton(
            text = stringResource(R.string.mic_needed_allow),
            onClick = onAllow,
            modifier = Modifier.fillMaxWidth().testTag("grant_mic_button"),
            icon = R.drawable.ic_mic,
        )
    }
}

/** Shown in place of a Hindi question until the app can understand spoken Hindi. */
@Composable
fun HindiVoiceNeeded(status: ModelPackStatus, hasFailed: Boolean, onDownload: () -> Unit, onCancel: () -> Unit) {
    NoticeCard(stringResource(R.string.hindi_needed_title), stringResource(R.string.hindi_needed_text)) {
        PackDownload(status, hasFailed, name = "hindi", onDownload = onDownload, onCancel = onCancel)
    }
}

@Composable
fun NoticeCard(title: String, text: String, action: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge).padding(18.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = BolBuddyColors.NeutralInk)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.MutedText)
        action()
    }
}

/** [count] of [of] stars earned. */
@Composable
fun StarRow(count: Int, spoken: String, modifier: Modifier = Modifier, of: Int = MOST_STARS, size: Dp = 44.dp, emptyColor: Color = BolBuddyColors.EmptyStar) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier.clearAndSetSemantics { contentDescription = spoken }) {
        repeat(of) { index ->
            Icon(
                imageVector = if (index < count) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                contentDescription = null,
                tint = if (index < count) BolBuddyColors.StarGold else emptyColor,
                modifier = Modifier.size(size),
            )
        }
    }
}
