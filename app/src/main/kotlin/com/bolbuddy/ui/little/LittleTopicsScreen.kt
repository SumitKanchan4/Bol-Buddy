package com.bolbuddy.ui.little

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.LittleTopic
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.topics.TopicState
import com.bolbuddy.ui.components.MithuSays
import com.bolbuddy.ui.components.OneLineText
import com.bolbuddy.ui.components.ReadAloudButton
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.components.StatusBarIcons
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.practice.StarRow
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val PageSide = 16.dp
private val TileGap = 14.dp
private val SmallestTile = 146.dp
private val TileShape = RoundedCornerShape(30.dp)
private val PictureSize = 92.dp
private val StarSize = 20.dp
private val tileColors = listOf(BolBuddyColors.LittleMint, BolBuddyColors.LittlePink, BolBuddyColors.CardSurface, BolBuddyColors.SoftBlueBg)

/** The picture topics for a child who cannot read: each tile shows the first picture of its topic. */
@Composable
fun LittleTopicsScreen(
    topicState: TopicState,
    languageTag: String,
    /** The finished rounds by topic. */
    finishedRounds: Map<String, Int>,
    readPicture: suspend (String) -> ByteArray?,
    ttsEngine: TtsEngine?,
    onHome: () -> Unit,
    onOpen: (LittleTopic) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reader = rememberPageReader(ttsEngine)
    StatusBarIcons(isLight = false)
    Box(modifier.fillMaxSize().background(BolBuddyColors.AmberBg).statusBarsPadding().navigationBarsPadding()) {
        Column {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = PageSide, end = PageSide, top = 12.dp),
            ) {
                RoundButton(R.drawable.ic_home, stringResource(R.string.little_home), onHome, Modifier.testTag("little_home"))
                Text(
                    text = stringResource(R.string.little_topics_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = BolBuddyColors.NeutralInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                ReadAloudButton(reader, stringResource(R.string.little_topics_read))
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(SmallestTile),
                horizontalArrangement = Arrangement.spacedBy(TileGap),
                verticalArrangement = Arrangement.spacedBy(TileGap),
                contentPadding = PaddingValues(PageSide),
                modifier = Modifier.testTag("little_topics"),
            ) {
                itemsIndexed(topicState.topics, key = { _, topic -> topic.id }) { index, topic ->
                    TopicTile(topic, languageTag, finishedRounds[topic.id] ?: 0, tileColors[index % tileColors.size], readPicture) {
                        reader.stop()
                        onOpen(topic)
                    }
                }
                if (topicState.folder == null && topicState.topics.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(if (topicState.isDownloading) R.string.little_topics_coming else R.string.little_topics_need_internet),
                            style = MaterialTheme.typography.bodyLarge,
                            color = BolBuddyColors.NeutralInk,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("little_topics_note"),
                        )
                    }
                }
            }
        }
        MithuSays(reader.words, Modifier.align(Alignment.BottomCenter).padding(PageSide))
    }
}

@Composable
private fun TopicTile(
    topic: LittleTopic,
    languageTag: String,
    finishedRounds: Int,
    color: Color,
    readPicture: suspend (String) -> ByteArray?,
    onClick: () -> Unit,
) {
    val stars = finishedRounds.coerceAtMost(topic.rounds)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(color)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp)
            .testTag("little_topic_${topic.id}"),
    ) {
        TopicPicture(topic.words.first().picture, readPicture, Modifier.size(PictureSize))
        OneLineText(AnnotatedString(topic.name(languageTag)), MaterialTheme.typography.headlineSmall.copy(color = BolBuddyColors.NeutralInk))
        StarRow(
            count = stars,
            spoken = stringResource(R.string.little_topic_stars, stars, topic.rounds),
            of = topic.rounds,
            size = StarSize,
            emptyColor = BolBuddyColors.MutedText,
        )
    }
}

/** Loads its file away from the main thread. The word beside it says what it is, so it has no description. */
@Composable
internal fun TopicPicture(name: String, readPicture: suspend (String) -> ByteArray?, modifier: Modifier = Modifier) {
    val picture by produceState<ImageBitmap?>(null, name) {
        value = readPicture(name)?.let { bytes ->
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
        }
    }
    Box(modifier) { picture?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) } }
}
