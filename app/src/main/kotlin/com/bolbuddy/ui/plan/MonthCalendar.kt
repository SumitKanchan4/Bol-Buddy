package com.bolbuddy.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.components.currentLocale
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

private const val MONTH_AND_YEAR_PATTERN = "LLLL yyyy"
private const val DAYS_IN_A_WEEK = 7
private const val DOTS_ON_A_DAY = 3
private val DayCellMinHeight = 54.dp
private val DayCellShape = RoundedCornerShape(10.dp)
private val SwitchHeight = 48.dp

/** How one day of a month looks, and what a screen reader says for it. */
internal class DayLook(val description: String, val background: Color, val dots: List<Color> = emptyList(), val isOpen: Boolean = true)

/** Goes from this month to the later ones. A month that is over cannot be planned. */
@Composable
internal fun MonthSwitch(today: LocalDate, month: YearMonth, onShow: (YearMonth) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (month > YearMonth.from(today)) {
            RoundButton(
                icon = R.drawable.ic_back,
                description = stringResource(R.string.plan_month_before),
                onClick = { onShow(month.minusMonths(1)) },
                modifier = Modifier.testTag("plan_month_before"),
            )
        } else {
            Spacer(Modifier.size(SwitchHeight))
        }
        Text(
            text = month.atDay(1).written(MONTH_AND_YEAR_PATTERN),
            style = MaterialTheme.typography.titleLarge,
            color = BolBuddyColors.NeutralInk,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() }.testTag("plan_month_name"),
        )
        RoundButton(
            icon = R.drawable.ic_next,
            description = stringResource(R.string.plan_month_next),
            onClick = { onShow(month.plusMonths(1)) },
            modifier = Modifier.testTag("plan_month_next"),
        )
    }
}

@Composable
internal fun MonthCard(month: YearMonth, picked: LocalDate?, look: @Composable (LocalDate) -> DayLook, onPick: (LocalDate) -> Unit) {
    val emptyBefore = month.atDay(1).dayOfWeek.value - 1
    val days = List(emptyBefore) { null } + (1..month.lengthOfMonth()).map(month::atDay)
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge)
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .selectableGroup(),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.clearAndSetSemantics {}) {
            DayOfWeek.entries.forEach { weekday ->
                Text(
                    text = weekday.getDisplayName(TextStyle.NARROW, currentLocale()),
                    style = MaterialTheme.typography.bodySmall,
                    color = BolBuddyColors.MutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        days.chunked(DAYS_IN_A_WEEK).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { day ->
                    if (day == null) Spacer(Modifier.weight(1f)) else DayCell(day, look(day), day == picked, onPick, Modifier.weight(1f))
                }
                repeat(DAYS_IN_A_WEEK - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, look: DayLook, isPicked: Boolean, onPick: (LocalDate) -> Unit, modifier: Modifier) {
    val isDark = look.background == BolBuddyColors.NeutralInk
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(DayCellShape)
            .background(look.background)
            .border(3.dp, if (isPicked) BolBuddyColors.PrimaryBlue else Color.Transparent, DayCellShape)
            .selectable(selected = isPicked, enabled = look.isOpen, role = Role.RadioButton, onClick = { onPick(day) })
            .testTag("plan_date_${day.dayOfMonth}")
            .clearAndSetSemantics { contentDescription = look.description }
            .heightIn(min = DayCellMinHeight)
            .padding(top = 6.dp, bottom = 5.dp),
    ) {
        Text(
            text = "${day.dayOfMonth}",
            style = MaterialTheme.typography.titleSmall,
            color = when {
                isDark -> Color.White
                look.isOpen -> BolBuddyColors.NeutralInk
                else -> BolBuddyColors.DashedLine
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            // On the dark cell of today, a dark subject colour would not show.
            look.dots.take(DOTS_ON_A_DAY).forEach { Box(Modifier.size(8.dp).background(if (isDark) BolBuddyColors.StarGold else it, RoundedCornerShape(3.dp))) }
        }
    }
}
