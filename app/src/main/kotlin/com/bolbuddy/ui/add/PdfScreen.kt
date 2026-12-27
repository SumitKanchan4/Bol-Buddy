package com.bolbuddy.ui.add

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlinx.coroutines.CancellationException

/** As many as from the gallery: each page is looked at before it is read. */
const val MAX_PAGES = 10

private val SmallestSheet = 140.dp
private const val A4 = 210f / 297f

/** The pages of a PDF, small, to tap the ones that are wanted. */
@Composable
fun PdfScreen(
    uiState: PdfUiState,
    preview: suspend (String) -> Bitmap,
    onToggle: (Int) -> Unit,
    onRead: () -> Unit,
    onBack: () -> Unit,
    ttsEngine: TtsEngine? = null,
) {
    val title = stringResource(
        when {
            uiState.cannotOpen -> R.string.pdf_cannot_open
            uiState.pages.isEmpty() -> R.string.photo_looking
            else -> R.string.pdf_title
        },
    )
    val help = when {
        uiState.cannotOpen -> stringResource(R.string.pdf_cannot_open_help)
        uiState.pages.isEmpty() -> null
        else -> stringResource(R.string.pdf_help, MAX_PAGES)
    }
    Column(Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding()) {
        PageHeader(
            title = title,
            subtitle = help,
            pageText = listOfNotNull(title, help).joinToString(". "),
            reader = rememberPageReader(ttsEngine),
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
        )
        if (uiState.pages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.mithu_sit), contentDescription = null, modifier = Modifier.size(150.dp, 180.dp))
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(SmallestSheet),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).testTag("pdf_pages"),
            ) {
                items(uiState.pages.size) { number ->
                    val isChosen = number in uiState.chosen
                    Sheet(uiState.pages[number], number, isChosen, isEnabled = isChosen || !uiState.isFull, preview) { onToggle(number) }
                }
            }
        }
        when {
            uiState.cannotOpen -> GoldButton(stringResource(R.string.pdf_back), onBack, Modifier.fillMaxWidth().padding(16.dp).testTag("pdf_back"))
            uiState.chosen.isNotEmpty() -> GoldButton(
                text = pluralStringResource(R.plurals.pdf_read, uiState.chosen.size, uiState.chosen.size),
                onClick = onRead,
                modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("pdf_read"),
            )
        }
    }
}

@Composable
private fun Sheet(page: String, number: Int, isChosen: Boolean, isEnabled: Boolean, preview: suspend (String) -> Bitmap, onToggle: () -> Unit) {
    val image by produceState<ImageBitmap?>(null, page) {
        value = try {
            preview(page).asImageBitmap()
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            null // the number is still there, and the next page says that it does not open
        }
    }
    Column(
        Modifier
            .clip(CardShape)
            .background(BolBuddyColors.CardSurface)
            .border(if (isChosen) 4.dp else 1.dp, if (isChosen) BolBuddyColors.StarGold else BolBuddyColors.ButtonEdge, CardShape)
            .toggleable(value = isChosen, enabled = isEnabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(8.dp)
            .testTag("pdf_page_${number + 1}"),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(A4), contentAlignment = Alignment.Center) {
            image?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
        ) {
            Text(stringResource(R.string.pdf_page, number + 1), style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk)
            if (isChosen) Icon(painterResource(R.drawable.ic_tick), contentDescription = null, tint = BolBuddyColors.NeutralInk, modifier = Modifier.size(24.dp))
        }
    }
}
