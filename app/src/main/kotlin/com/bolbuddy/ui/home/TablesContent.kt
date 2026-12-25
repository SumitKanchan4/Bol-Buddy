package com.bolbuddy.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.slate
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlinx.coroutines.launch

private const val TILES_IN_A_ROW = 4
private val TileShape = RoundedCornerShape(14.dp)
private val TileMinHeight = 58.dp
private val TileGap = 10.dp

/** The slate with every table. The child picks one, then says it in order, in any order, or mixed with the smaller ones. */
@Composable
internal fun TablesContent(
    masteredTables: Set<Int>,
    nextTable: Int?,
    reader: PageReader,
    onBack: () -> Unit,
    onSayInOrder: (table: Int) -> Unit,
    onAnyOrder: (fromTable: Int, toTable: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var picked by rememberSaveable { mutableIntStateOf(nextTable ?: TableSessionEngine.MAX_TABLE) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Column(modifier = modifier.fillMaxSize().background(BolBuddyColors.SlateWall)) {
        PageHeader(
            title = stringResource(R.string.home_tables),
            subtitle = stringResource(R.string.tables_subtitle),
            pageText = stringResource(R.string.tables_read),
            reader = reader,
            onBack = onBack,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(TileGap),
                modifier = Modifier.fillMaxWidth().slate(frame = 12.dp).padding(TileGap).selectableGroup(),
            ) {
                (TableSessionEngine.MIN_TABLE..TableSessionEngine.MAX_TABLE).chunked(TILES_IN_A_ROW).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                        row.forEach { table ->
                            TableTile(table, table in masteredTables, table == picked, Modifier.weight(1f)) {
                                picked = table
                                // On a small phone the buttons for the picked table are below the slate.
                                scope.launch { scroll.animateScrollTo(scroll.maxValue) }
                            }
                        }
                        repeat(TILES_IN_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.clearAndSetSemantics {}, // every table says this itself
            ) {
                ColourKey(BolBuddyColors.StarGold, stringResource(R.string.tables_known))
                ColourKey(BolBuddyColors.SlateTile, stringResource(R.string.tables_learning))
            }
            Text(
                text = stringResource(R.string.tables_say, picked),
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                modifier = Modifier.testTag("picked_table"),
            )
            GoldButton(
                text = stringResource(R.string.tables_in_order, picked, TableSessionEngine.DEFAULT_MAX_MULTIPLIER),
                onClick = { onSayInOrder(picked) },
                modifier = Modifier.fillMaxWidth().testTag("table_in_order"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlainButton(
                    text = stringResource(R.string.tables_any_order),
                    onClick = { onAnyOrder(picked, picked) },
                    icon = R.drawable.ic_shuffle,
                    modifier = Modifier.weight(1f).testTag("table_any_order"),
                )
                if (picked > TableSessionEngine.MIN_TABLE) {
                    PlainButton(
                        text = stringResource(R.string.tables_mix, TableSessionEngine.MIN_TABLE, picked),
                        onClick = { onAnyOrder(TableSessionEngine.MIN_TABLE, picked) },
                        modifier = Modifier.weight(1f).testTag("table_mix"),
                    )
                }
            }
        }
    }
}

@Composable
private fun TableTile(table: Int, isKnown: Boolean, isPicked: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val spoken = stringResource(if (isKnown) R.string.tables_tile_known else R.string.home_table_title, table)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(TileShape)
            .background(if (isKnown) BolBuddyColors.StarGold else BolBuddyColors.SlateTile)
            .border(4.dp, if (isPicked) Color.White else Color.Transparent, TileShape)
            .selectable(selected = isPicked, role = Role.RadioButton, onClick = onPick)
            .semantics { contentDescription = spoken }
            .heightIn(min = TileMinHeight)
            .testTag("table_$table"),
    ) {
        Text(
            text = "$table",
            style = MaterialTheme.typography.headlineMedium,
            color = if (isKnown) BolBuddyColors.NeutralInk else Color.White,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun ColourKey(color: Color, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp).background(color, RoundedCornerShape(5.dp)))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Color.White)
    }
}
