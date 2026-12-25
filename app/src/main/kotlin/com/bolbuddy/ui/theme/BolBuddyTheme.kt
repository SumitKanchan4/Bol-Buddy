package com.bolbuddy.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp
import com.bolbuddy.R

/** Every colour in the app, taken from the agreed notebook prototype (ADR-017). */
object BolBuddyColors {
    val PrimaryBlue = Color(0xFF2546D0)
    val DeepBlue = Color(0xFF1A2F8F)
    val SoftBlueBg = Color(0xFFDCE6FF)
    val NeutralInk = Color(0xFF1B2559)

    val GreenBg = Color(0xFFDDF6E3)
    val GreenAccent = Color(0xFF16A34A)
    val GreenInk = Color(0xFF14713A)

    val AmberBg = Color(0xFFFFF0CC)
    val AmberInk = Color(0xFF7A4A00)

    val RedBg = Color(0xFFFFE4E0)
    val RedAccent = Color(0xFFDC2626)
    val RedInk = Color(0xFFB3261E)

    val StarGold = Color(0xFFFFB724)
    val GoldEdge = Color(0xFFD68B00)

    /** Outline of a star not earned, on the blue header. */
    val EmptyStar = Color(0xFF9DB2F5)
    val CardSurface = Color(0xFFFFFFFF)
    val PageBackground = Color(0xFFF4F7FF)
    val MutedText = Color(0xFF525D86)

    /** The solid edge under cards and the bottom bar. */
    val CardEdge = Color(0xFFD3DCF5)
    val DashedLine = Color(0xFF8FA2DA)

    /** A bar of a chart. The picked one is [PrimaryBlue]. */
    val ChartBar = Color(0xFF758DED)

    /** Border and lower edge of a white button. */
    val ButtonEdge = Color(0xFFC5D0EE)

    /** The line in a book where the child stopped. */
    val LineHighlight = Color(0xFFFFF3D6)

    /** The line of a poem to say now. */
    val CurrentLine = Color(0xFFFFE9B8)

    val CoverMaths = Color(0xFF2F56D9)
    val CoverEnglish = Color(0xFFB82E66)
    val CoverHindi = Color(0xFFB94A08)
    val CoverScience = Color(0xFF0E7560)
    val CoverOther = Color(0xFF6A45C2)
    val CoverRuling = Color.White.copy(alpha = 0.17f)
    val CoverSpine = Color.Black.copy(alpha = 0.2f)
    val CoverEdge = NeutralInk.copy(alpha = 0.16f)
    val LabelMargin = Color(0xFFE8708F)
    val LabelRule = Color(0xFFB9C8F2)

    /** The two inner lines of a copybook. */
    val CopybookLine = Color(0xFF8FA8EC)

    /** The KG pages: one strong colour for each thing to do. */
    val LittleYellow = Color(0xFFFFCB4D)
    val LittleMint = Color(0xFFDCF3E4)
    val LittleNight = Color(0xFF2B3F9E)
    val LittlePink = Color(0xFFFFDCE8)
    val LittleGood = Color(0xFFBFEBCB)
    val GreenEdge = Color(0xFF0C4A25)

    val Slate = Color(0xFF22313A)
    val SlateWall = Color(0xFF31454F)

    /** The wall behind the slate, green while things go well and red just after a miss. */
    val SlateGreen = Color(0xFF1F5A45)
    val SlateRed = Color(0xFF8E2A22)
    val ChalkGreen = Color(0xFF7FE3A0)
    val ChalkRed = Color(0xFFFF9C8F)
    val ChalkFaint = Color(0xFFA9BDC6)
    val SlateTile = Color(0xFF3E5662)
    val SlateChalk = Color(0xFFD8E4E8)
    val SlateFrame = Color(0xFFC98B4B)
}

private val LightColors = lightColorScheme(
    primary = BolBuddyColors.PrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = BolBuddyColors.SoftBlueBg,
    onPrimaryContainer = BolBuddyColors.NeutralInk,
    background = BolBuddyColors.PageBackground,
    onBackground = BolBuddyColors.NeutralInk,
    surface = BolBuddyColors.CardSurface,
    onSurface = BolBuddyColors.NeutralInk,
    onSurfaceVariant = BolBuddyColors.MutedText,
    // Menus and dialogs
    surfaceContainer = BolBuddyColors.CardSurface,
    surfaceContainerHigh = BolBuddyColors.CardSurface,
)

@OptIn(ExperimentalTextApi::class)
private fun baloo(weight: FontWeight) =
    Font(R.font.baloo2, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

/** Rounded and friendly, for headings and buttons. */
private val HeadingFont = FontFamily(
    listOf(FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map(::baloo),
)

/** Made for reading English and Hindi at small sizes. */
private val ReadingFont = FontFamily(
    Font(R.font.mukta_regular, FontWeight.Normal),
    Font(R.font.mukta_semibold, FontWeight.SemiBold),
    Font(R.font.mukta_bold, FontWeight.Bold),
)

/** The child's own letters in dictation. */
val HandwritingStyle = TextStyle(fontFamily = FontFamily(Font(R.font.kalam_regular)), fontSize = 66.sp, lineHeight = 108.sp)

/** The one word, letter or number of a KG page. */
val LittleWordStyle = TextStyle(fontFamily = HeadingFont, fontWeight = FontWeight.ExtraBold, fontSize = 74.sp, lineHeight = 84.sp)

private val BolBuddyTypography = Typography().run {
    fun TextStyle.heading(size: Int, line: Int, weight: FontWeight) =
        copy(
            fontFamily = HeadingFont,
            fontSize = size.sp,
            lineHeight = line.sp,
            fontWeight = weight,
            letterSpacing = 0.sp,
            lineBreak = LineBreak.Heading, // two even lines instead of a long and a short one
        )

    fun TextStyle.reading(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        copy(fontFamily = ReadingFont, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)

    copy(
        displayLarge = displayLarge.heading(56, 64, FontWeight.ExtraBold),
        headlineLarge = headlineLarge.heading(31, 34, FontWeight.ExtraBold),
        headlineMedium = headlineMedium.heading(26, 30, FontWeight.ExtraBold),
        headlineSmall = headlineSmall.heading(24, 28, FontWeight.Bold),
        titleLarge = titleLarge.heading(21, 25, FontWeight.Bold),
        titleMedium = titleMedium.heading(18, 23, FontWeight.Bold),
        titleSmall = titleSmall.heading(16, 21, FontWeight.Bold),
        bodyLarge = bodyLarge.reading(16, 22),
        bodyMedium = bodyMedium.reading(15, 20),
        bodySmall = bodySmall.reading(14, 19),
        labelLarge = labelLarge.reading(15, 20, FontWeight.SemiBold),
        labelMedium = labelMedium.reading(14, 18, FontWeight.SemiBold),
        labelSmall = labelSmall.reading(13, 17, FontWeight.SemiBold),
    )
}

@Composable
fun BolBuddyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = BolBuddyTypography,
    ) {
        // Pages that are not inside a Scaffold would write in black.
        CompositionLocalProvider(LocalContentColor provides BolBuddyColors.NeutralInk, content = content)
    }
}
