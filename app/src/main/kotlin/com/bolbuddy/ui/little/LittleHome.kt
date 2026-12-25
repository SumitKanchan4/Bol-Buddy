package com.bolbuddy.ui.little

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.ui.components.MithuSays
import com.bolbuddy.ui.components.OneLineText
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.ReadAloudButton
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.home.KidSwitcher
import com.bolbuddy.ui.practice.StarRow
import com.bolbuddy.ui.practice.TextLink
import com.bolbuddy.ui.theme.BolBuddyColors
import com.bolbuddy.ui.theme.LittleWordStyle

private const val STARS_IN_A_DAY = 5
private val PageSide = 16.dp
private val SheetCurve = 36.dp
private val TileHeights = 140.dp..200.dp
private val TileGap = 14.dp

/** Below this height Mithu gets smaller, so that all four pictures are in sight: a small child does not scroll. */
private val SmallPage = 700.dp
private val MithuHeight = 164.dp
private val SmallMithuHeight = 116.dp
private const val MITHU_WIDTH = 120f / 144f
private val TopRowHeight = 60.dp
private val PictureSize = 98.dp
private val Round = 34.dp
private val Pointed = 10.dp

/** Home of a child who cannot read yet: Mithu and four big pictures, no lists and no tabs. */
@Composable
internal fun LittleHomeContent(
    uiState: HomeUiState,
    reader: PageReader,
    onChangeKid: () -> Unit,
    onOpenSettings: () -> Unit,
    onStart: (LittleKind) -> Unit,
    onOpenPoem: (PoemItemEntity) -> Unit,
    onOpenTab: (HomeTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isChoosingPoem by remember { mutableStateOf(false) }
    val noPoems = stringResource(R.string.little_no_poems)

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(BolBuddyColors.LittleYellow).statusBarsPadding().background(BolBuddyColors.CardSurface)) {
        val isSmall = maxHeight < SmallPage
        val mithuHeight = if (isSmall) SmallMithuHeight else MithuHeight
        val tileHeight = ((maxHeight - TopRowHeight - mithuHeight - SheetCurve - TileGap * 2) / 2).coerceIn(TileHeights)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(modifier = Modifier.fillMaxWidth().background(BolBuddyColors.LittleYellow)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = PageSide, end = PageSide, top = 12.dp),
                ) {
                    Row(Modifier.weight(1f)) { KidSwitcher(uiState.profile, onChangeKid, color = BolBuddyColors.CardSurface) }
                    RoundButton(R.drawable.ic_settings, stringResource(R.string.kid_parents), onOpenSettings, Modifier.testTag("open_settings"))
                    ReadAloudButton(reader, stringResource(R.string.little_read, uiState.kidName))
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(horizontal = PageSide)) {
                    Image(
                        painter = painterResource(R.drawable.mithu_talk),
                        contentDescription = null,
                        modifier = Modifier.size(width = mithuHeight * MITHU_WIDTH, height = mithuHeight),
                    )
                    Text(
                        text = stringResource(R.string.little_hello, uiState.kidName),
                        style = if (isSmall) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                        color = BolBuddyColors.NeutralInk,
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 12.dp, bottom = if (isSmall) 24.dp else 58.dp)
                            .background(BolBuddyColors.CardSurface, RoundedCornerShape(26.dp, 26.dp, 26.dp, 4.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .semantics { heading() }
                            .testTag("little_hello"),
                    )
                }
                // The upper edge of the white sheet, with Mithu standing behind it.
                Box(
                    Modifier
                        .offset(y = 1.dp)
                        .fillMaxWidth()
                        .height(SheetCurve)
                        .background(BolBuddyColors.CardSurface, RoundedCornerShape(topStart = SheetCurve, topEnd = SheetCurve)),
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(TileGap),
                modifier = Modifier.fillMaxWidth().padding(start = PageSide, end = PageSide, bottom = PageSide),
            ) {
                fun start(kind: LittleKind) {
                    reader.stop()
                    onStart(kind)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                    Tile(
                        name = stringResource(R.string.little_words),
                        color = BolBuddyColors.LittleMint,
                        shape = RoundedCornerShape(Round, Round, Pointed, Round),
                        onClick = { start(LittleKind.WORDS) },
                        modifier = Modifier.weight(1f).height(tileHeight).testTag("little_words"),
                    ) { Image(painterResource(R.drawable.pic_mango), contentDescription = null, modifier = Modifier.size(PictureSize)) }
                    Tile(
                        name = stringResource(R.string.little_poems),
                        color = BolBuddyColors.LittleNight,
                        shape = RoundedCornerShape(Round, Round, Round, Pointed),
                        onClick = {
                            reader.stop()
                            uiState.poems.singleOrNull()?.let(onOpenPoem) ?: run {
                                isChoosingPoem = true
                                if (uiState.poems.isEmpty()) reader.toggle(noPoems)
                            }
                        },
                        modifier = Modifier.weight(1f).height(tileHeight).testTag("little_poems"),
                    ) { Image(painterResource(R.drawable.pic_moon), contentDescription = null, modifier = Modifier.size(PictureSize)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                    Tile(
                        name = stringResource(R.string.little_letters),
                        color = BolBuddyColors.LittlePink,
                        shape = RoundedCornerShape(Round, Pointed, Round, Round),
                        onClick = { start(LittleKind.LETTERS) },
                        modifier = Modifier.weight(1f).height(tileHeight).testTag("little_letters"),
                    ) {
                        OneLineText(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = BolBuddyColors.CoverEnglish)) { append(FIRST_HINDI_LETTER) }
                                withStyle(SpanStyle(color = BolBuddyColors.CoverMaths)) { append(FIRST_ENGLISH_LETTER) }
                            },
                            style = LittleWordStyle,
                        )
                    }
                    Tile(
                        name = stringResource(R.string.little_numbers),
                        color = BolBuddyColors.Slate,
                        shape = RoundedCornerShape(Pointed, Round, Round, Round),
                        onClick = { start(LittleKind.NUMBERS) },
                        modifier = Modifier.weight(1f).height(tileHeight).testTag("little_numbers"),
                    ) { OneLineText(AnnotatedString(FIRST_NUMBERS), LittleWordStyle.copy(color = BolBuddyColors.StarGold)) }
                }
                val stars = uiState.littleStars.coerceAtMost(STARS_IN_A_DAY)
                StarRow(
                    count = stars,
                    spoken = stringResource(R.string.little_stars_today, stars, STARS_IN_A_DAY),
                    modifier = Modifier.align(Alignment.CenterHorizontally).testTag("little_stars"),
                    of = STARS_IN_A_DAY,
                    emptyColor = BolBuddyColors.LabelRule,
                )
                GrownUps(onOpenTab)
            }
        }
        MithuSays(reader.words, Modifier.align(Alignment.BottomCenter).padding(PageSide))
    }

    if (isChoosingPoem) {
        PoemSheet(
            poems = uiState.poems,
            onDismiss = {
                isChoosingPoem = false
                reader.stop()
            },
            onChoose = { poem ->
                isChoosingPoem = false
                onOpenPoem(poem)
            },
        )
    }
}

/** The first things a child learns to write, as pictures of what is behind the tile. */
private const val FIRST_HINDI_LETTER = "अ"
private const val FIRST_ENGLISH_LETTER = "A"
private const val FIRST_NUMBERS = "1 2 3"

/** [picture] says what it is for a child who cannot read [name]. */
@Composable
private fun Tile(
    name: String,
    color: Color,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    picture: @Composable () -> Unit,
) {
    val isDark = color == BolBuddyColors.LittleNight || color == BolBuddyColors.Slate
    CompositionLocalProvider(LocalContentColor provides if (isDark) Color.White else BolBuddyColors.NeutralInk) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = modifier
                .clip(shape)
                .background(color)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).clearAndSetSemantics {}) { picture() }
            OneLineText(AnnotatedString(name), MaterialTheme.typography.headlineMedium)
        }
    }
}

/** The way to everything a KG child does not need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrownUps(onOpenTab: (HomeTab) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.little_grown_ups),
            style = MaterialTheme.typography.bodyLarge,
            color = BolBuddyColors.MutedText,
            modifier = Modifier.align(Alignment.CenterVertically),
        )
        HomeTab.entries.filter { it != HomeTab.HOME }.forEach { tab ->
            TextLink(stringResource(tab.label), onClick = { onOpenTab(tab) }, modifier = Modifier.testTag("little_open_${tab.name.lowercase()}"))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PoemSheet(poems: List<PoemItemEntity>, onDismiss: () -> Unit, onChoose: (PoemItemEntity) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BolBuddyColors.PageBackground,
        contentColor = BolBuddyColors.NeutralInk,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(TileGap),
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = PageSide, end = PageSide, bottom = 24.dp),
        ) {
            Text(
                text = stringResource(if (poems.isEmpty()) R.string.little_no_poems else R.string.little_which_poem),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.testTag("little_poem_title"),
            )
            poems.forEach { poem ->
                PlainButton(poem.title, onClick = { onChoose(poem) }, modifier = Modifier.fillMaxWidth().testTag("little_poem_${poem.id}"), icon = R.drawable.ic_poem)
            }
        }
    }
}
