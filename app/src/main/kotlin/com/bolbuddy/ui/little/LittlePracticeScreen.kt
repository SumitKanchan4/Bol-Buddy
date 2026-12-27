package com.bolbuddy.ui.little

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bolbuddy.R
import com.bolbuddy.core.domain.LittleCard
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.core.domain.LittleLessons
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.OneLineText
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.components.StatusBarIcons
import com.bolbuddy.ui.components.languageName
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.practice.HindiVoiceNeeded
import com.bolbuddy.ui.practice.MicButton
import com.bolbuddy.ui.practice.MicSize
import com.bolbuddy.ui.practice.MicrophoneAccess
import com.bolbuddy.ui.practice.MicrophoneNeeded
import com.bolbuddy.ui.practice.StarRow
import com.bolbuddy.ui.practice.rememberMicrophoneAccess
import com.bolbuddy.ui.theme.BolBuddyColors
import com.bolbuddy.ui.theme.LittleWordStyle
import com.bolbuddy.voice.VoicePackState
import kotlin.math.ceil
import kotlin.math.sqrt

private val PageSide = 16.dp
private val LargestDisc = 262.dp

private val SmallestDisc = 104.dp
private const val DISC_OF_WIDTH = 0.74f
private val LanguageButtonHeight = 48.dp
private val CardGap = 6.dp

/** The part of a circle that a square inside it can fill. */
private const val SQUARE_IN_CIRCLE = 0.68f
private const val EMOJI_OF_CELL = 0.8f

/** One picture card at a time: Mithu says it, the child says it. */
@Composable
fun LittlePracticeScreen(
    uiState: LittlePracticeState,
    packState: VoicePackState,
    readPicture: suspend (String) -> ByteArray?,
    onHome: () -> Unit,
    onSayCard: () -> Unit,
    onMicTap: () -> Unit,
    onMicAllowed: (Boolean) -> Unit,
    onChangeLanguage: (String) -> Unit,
    onNext: () -> Unit,
    onNextRound: () -> Unit,
    onDownloadHindi: () -> Unit,
    onCancelDownload: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
    autoRequestPermission: Boolean = true,
    initialPermissionGrantedOverride: Boolean? = null,
) {
    val microphone = rememberMicrophoneAccess(autoRequestPermission, initialPermissionGrantedOverride, onPause)
    LaunchedEffect(microphone.isAllowed) { onMicAllowed(microphone.isAllowed) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { onResume() }
    StatusBarIcons(isLight = false)
    val isGood = uiState.isHeard || uiState.isRoundDone
    val background by animateColorAsState(if (isGood) BolBuddyColors.LittleGood else BolBuddyColors.AmberBg, label = "littleBackground")

    Column(modifier = modifier.fillMaxSize().background(background).statusBarsPadding().navigationBarsPadding()) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = PageSide, end = PageSide, top = 12.dp),
        ) {
            RoundButton(R.drawable.ic_home, stringResource(R.string.little_home), onHome, Modifier.testTag("little_home"))
            StarRow(
                count = uiState.stars,
                spoken = stringResource(R.string.result_stars, uiState.stars),
                modifier = Modifier.testTag("little_round_stars"),
                emptyColor = BolBuddyColors.GoldEdge,
            )
            RoundButton(R.drawable.ic_speak, stringResource(R.string.little_hear), onSayCard, Modifier.testTag("little_hear"))
        }
        val card = uiState.card
        if (card == null) {
            if (uiState.isRoundDone) RoundDone(onNextRound, onHome)
            return@Column
        }
        BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(CardGap),
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = PageSide, vertical = CardGap),
            ) {
                val notice = noticeFor(uiState, microphone, packState, onDownloadHindi, onCancelDownload)
                PictureOverWords(
                    largest = min(LargestDisc, this@BoxWithConstraints.maxWidth * DISC_OF_WIDTH),
                    height = if (notice == null) this@BoxWithConstraints.maxHeight - CardGap * 2 else 0.dp,
                    picture = { PictureDisc(card, readPicture) },
                    words = { CardText(card, onChangeLanguage) },
                )
                notice?.invoke()
            }
        }
        TurnRow(
            uiState = uiState,
            canListen = microphone.isAllowed && !uiState.needsPack,
            onMicTap = onMicTap,
            onNext = onNext,
            modifier = Modifier.padding(start = PageSide, end = PageSide, top = 8.dp, bottom = 24.dp),
        )
    }
}

/** The [picture] takes what the [words] leave of the [height], so that on a small phone the words stay in sight. */
@Composable
private fun PictureOverWords(largest: Dp, height: Dp, picture: @Composable () -> Unit, words: @Composable () -> Unit) {
    Layout(
        content = {
            Box(propagateMinConstraints = true) { picture() }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CardGap)) { words() }
        },
    ) { (pictureBox, wordsBox), constraints ->
        val below = wordsBox.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val size = (height.roundToPx() - below.height - CardGap.roundToPx()).coerceIn(SmallestDisc.roundToPx(), largest.roundToPx())
        val above = pictureBox.measure(Constraints.fixed(size, size))
        val width = maxOf(above.width, below.width)
        layout(width, above.height + CardGap.roundToPx() + below.height) {
            above.placeRelative((width - above.width) / 2, 0)
            below.placeRelative((width - below.width) / 2, above.height + CardGap.roundToPx())
        }
    }
}

/** Why the child cannot be heard, and what a grown-up can do about it. */
private fun noticeFor(
    uiState: LittlePracticeState,
    microphone: MicrophoneAccess,
    packState: VoicePackState,
    onDownloadHindi: () -> Unit,
    onCancelDownload: () -> Unit,
): (@Composable () -> Unit)? = when {
    uiState.isHeard -> null
    !microphone.isAllowed -> ({ MicrophoneNeeded(microphone.ask) })
    uiState.needsPack && uiState.languageTag == PoemTextNormalizer.LANG_HINDI ->
        ({ HindiVoiceNeeded(packState.hindiStatus, packState.hindiError != null, onDownloadHindi, onCancelDownload) })
    uiState.hasMicProblem -> ({ Notice(stringResource(R.string.practice_tip_mic_problem)) })
    uiState.hasNoVoice -> ({ Notice(stringResource(R.string.read_aloud_no_voice)) })
    else -> null
}

@Composable
private fun Notice(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.testTag("little_notice"))
}

/** Whose turn it is: Mithu, the child with the microphone, or the arrow to the next picture. */
@Composable
private fun TurnRow(uiState: LittlePracticeState, canListen: Boolean, onMicTap: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().heightIn(min = MicSize),
    ) {
        Box(Modifier.weight(1f)) {
            val mithu = when {
                uiState.isHeard -> R.drawable.mithu_joy
                uiState.isMithuSpeaking -> R.drawable.mithu_talk
                else -> R.drawable.mithu_sit
            }
            Image(painterResource(mithu), contentDescription = null, modifier = Modifier.size(width = 84.dp, height = 101.dp))
        }
        if (uiState.isHeard) {
            NextButton(MicSize, onNext)
        } else if (canListen) {
            MicButton(uiState.isListening, uiState.micAmplitude, onMicTap)
        }
        Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f)) {
            if (!uiState.isHeard && (uiState.canGoOn || !canListen)) {
                NextButton(72.dp, onNext)
            } else {
                val tip = stringResource(
                    when {
                        uiState.isHeard -> R.string.little_well_done
                        uiState.isMithuSpeaking -> R.string.little_mithu_speaks
                        else -> R.string.little_say
                    },
                )
                OneLineText(
                    text = AnnotatedString(tip),
                    style = MaterialTheme.typography.headlineMedium.copy(color = BolBuddyColors.NeutralInk),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("little_tip"),
                )
            }
        }
    }
}

@Composable
private fun NextButton(size: Dp, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .raised(CircleShape, BolBuddyColors.GreenInk, BolBuddyColors.GreenEdge, depth = 6.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("little_next"),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_next),
            contentDescription = stringResource(R.string.little_next),
            tint = BolBuddyColors.CardSurface,
            modifier = Modifier.size(size / 2),
        )
    }
}

/** The picture in a circle. A letter without a good picture stands there itself, and numbers are shown to be counted. */
@Composable
private fun PictureDisc(card: LittleCard, readPicture: suspend (String) -> ByteArray?) {
    val description = stringResource(R.string.little_picture, card.word)
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = Modifier.background(BolBuddyColors.CardSurface, CircleShape).clearAndSetSemantics { contentDescription = description },
    ) {
        val inside = maxWidth * SQUARE_IN_CIRCLE
        val drawing = when (card.picture) {
            LittleLessons.PICTURE_MANGO -> R.drawable.pic_mango
            LittleLessons.PICTURE_PARROT -> R.drawable.mithu_sit
            else -> null
        }
        when {
            card.kind == LittleKind.WORDS -> TopicPicture(card.picture, readPicture, Modifier.size(inside))
            drawing != null -> Image(painterResource(drawing), contentDescription = null, modifier = Modifier.size(inside))
            card.picture.isEmpty() -> PictureText(card.shown, inside, LittleWordStyle.copy(color = BolBuddyColors.CoverHindi))
            else -> {
                val columns = ceil(sqrt(card.count.toFloat())).toInt()
                val cell = inside / columns
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    (1..card.count).chunked(columns).forEach { row -> Row { row.forEach { _ -> PictureText(card.picture, cell) } } }
                }
            }
        }
    }
}

/** An emoji or a letter used as a picture: as large as its [cell], whatever text size the phone has. */
@Composable
private fun PictureText(text: String, cell: Dp, style: TextStyle = TextStyle()) {
    val size = with(LocalDensity.current) { (cell * EMOJI_OF_CELL).toSp() }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(cell)) {
        // An emoji is a little taller than its size, and must not be cut off.
        Text(text, style = style.copy(fontSize = size, lineHeight = TextUnit.Unspecified), softWrap = false, modifier = Modifier.wrapContentSize(unbounded = true))
    }
}

/** A letter or number is shown large with its word under it, unless the letter already stands in the circle. */
private val LittleCard.hasSecondWord: Boolean get() = kind != LittleKind.WORDS && picture.isNotEmpty()

/** What to say, and the same in the other language. That second word is also the button to change the language. */
@Composable
private fun CardText(card: LittleCard, onChangeLanguage: (String) -> Unit) {
    OneLineText(
        text = AnnotatedString(if (card.picture.isEmpty()) card.word else card.shown),
        style = LittleWordStyle.copy(color = BolBuddyColors.NeutralInk),
        modifier = Modifier.semantics { heading() }.testTag("little_word"),
    )
    if (card.hasSecondWord) {
        OneLineText(
            text = AnnotatedString(card.word),
            style = MaterialTheme.typography.headlineLarge.copy(color = BolBuddyColors.NeutralInk),
            modifier = Modifier.testTag("little_second_word"),
        )
    }
    val other = LittlePracticeViewModel.otherLanguage(card.languageTag)
    val otherName = languageName(other)
    val description = stringResource(R.string.little_change_language, otherName)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(bottom = CardGap)
            .raised(CircleShape, BolBuddyColors.CardSurface, BolBuddyColors.GoldEdge, depth = 3.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) { onChangeLanguage(other) }
            .heightIn(min = LanguageButtonHeight)
            .padding(horizontal = 22.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .testTag("little_language"),
    ) {
        Text(
            text = card.otherLanguage.ifEmpty { otherName },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = BolBuddyColors.NeutralInk,
        )
    }
}

@Composable
private fun RoundDone(onNextRound: () -> Unit, onHome: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PageSide),
    ) {
        Image(painterResource(R.drawable.mithu_joy), contentDescription = null, modifier = Modifier.size(width = 180.dp, height = 216.dp))
        Text(
            text = stringResource(R.string.little_round_done),
            style = MaterialTheme.typography.displayLarge,
            color = BolBuddyColors.NeutralInk,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("little_round_done"),
        )
        GoldButton(stringResource(R.string.little_more), onNextRound, Modifier.fillMaxWidth().testTag("little_more"), icon = R.drawable.ic_next)
        PlainButton(stringResource(R.string.little_home), onHome, Modifier.fillMaxWidth().testTag("little_done_home"), icon = R.drawable.ic_home)
    }
}
