package com.bolbuddy.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

import com.bolbuddy.core.domain.FeedbackSignal

object BolBuddyColors {
    val PrimaryBlue = Color(0xFF1565C0)
    val SoftBlueBg = Color(0xFFE3F2FD)
    val NeutralInk = Color(0xFF0D3B66)

    val GreenBg = Color(0xFFDCFCE7)
    val GreenAccent = Color(0xFF16A34A)
    val GreenInk = Color(0xFF14532D)

    val AmberBg = Color(0xFFFEF3C7)
    val AmberAccent = Color(0xFFD97706)
    val AmberInk = Color(0xFF78350F)

    val RedBg = Color(0xFFFEE2E2)
    val RedAccent = Color(0xFFDC2626)
    val RedInk = Color(0xFF7F1D1D)

    val StarGold = Color(0xFFF59E0B)
    val CardSurface = Color(0xFFFFFFFF)
    val PageBackground = Color(0xFFF8FAFC)
    val MutedText = Color(0xFF475569)
}

/**
 * Shared color trio (`background`, `accent`, `ink`) mapped cleanly from any [FeedbackSignal].
 */
data class FeedbackPalette(
    val background: Color,
    val accent: Color,
    val ink: Color,
)

fun resolveFeedbackPalette(signal: FeedbackSignal): FeedbackPalette = when (signal) {
    FeedbackSignal.NEUTRAL -> FeedbackPalette(BolBuddyColors.SoftBlueBg, BolBuddyColors.PrimaryBlue, BolBuddyColors.NeutralInk)
    FeedbackSignal.GREEN -> FeedbackPalette(BolBuddyColors.GreenBg, BolBuddyColors.GreenAccent, BolBuddyColors.GreenInk)
    FeedbackSignal.AMBER -> FeedbackPalette(BolBuddyColors.AmberBg, BolBuddyColors.AmberAccent, BolBuddyColors.AmberInk)
    FeedbackSignal.RED -> FeedbackPalette(BolBuddyColors.RedBg, BolBuddyColors.RedAccent, BolBuddyColors.RedInk)
}

private val LightColors = lightColorScheme(
    primary = BolBuddyColors.PrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = BolBuddyColors.SoftBlueBg,
    onPrimaryContainer = BolBuddyColors.NeutralInk,
    background = BolBuddyColors.PageBackground,
    surface = BolBuddyColors.CardSurface,
)

private val BolBuddyTypography = Typography(
    displayLarge = TextStyle(fontSize = 56.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 64.sp),
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 32.sp),
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp),
    titleMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
)

@Composable
fun BolBuddyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = BolBuddyTypography,
        content = content,
    )
}
