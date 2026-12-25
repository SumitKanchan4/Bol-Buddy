package com.bolbuddy.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer

/** One word in [style], made smaller only when it does not fit on the line. */
@Composable
fun OneLineText(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier) {
    BoxWithConstraints(contentAlignment = Alignment.Center, modifier = modifier) {
        val measured = rememberTextMeasurer().measure(text, style, softWrap = false).size.width.coerceAtLeast(1)
        val fit = (constraints.maxWidth.toFloat() / measured).coerceAtMost(1f)
        // Through pixels, because with large text Android makes small letters grow more than big ones.
        val fitting = with(LocalDensity.current) {
            style.copy(fontSize = (style.fontSize.toPx() * fit).toSp(), lineHeight = (style.lineHeight.toPx() * fit).toSp())
        }
        Text(text, style = fitting, softWrap = false, maxLines = 1)
    }
}
