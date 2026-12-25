package app.tidyfox.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.tidyfox.R

/** One variable font file; [opticalSize] opens it up for small text and tightens it for headlines. */
@OptIn(ExperimentalTextApi::class)
private fun bricolage(opticalSize: Float) = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold).map { weight ->
        Font(
            R.font.bricolage_grotesque,
            weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight), FontVariation.Setting("opsz", opticalSize)),
        )
    },
)

private val Text = bricolage(14f)
private val Headline = bricolage(36f)

private fun headline(size: Int, line: Int) =
    TextStyle(fontFamily = Headline, fontWeight = FontWeight.Medium, fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.025).em)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Text, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

internal val TidyfoxTypography = Typography(
    displayLarge = headline(52, 56),
    displayMedium = headline(44, 48),
    displaySmall = headline(37, 41),
    headlineLarge = headline(32, 36),
    headlineMedium = headline(29, 33),
    headlineSmall = headline(24, 29),
    titleLarge = headline(21, 26),
    titleMedium = text(16, 22, FontWeight.Medium),
    titleSmall = text(14, 20, FontWeight.Medium),
    bodyLarge = text(16, 23),
    bodyMedium = text(15, 21),
    bodySmall = text(13, 18),
    labelLarge = text(15, 20, FontWeight.Medium),
    labelMedium = text(13, 17, FontWeight.Medium),
    labelSmall = text(12, 16, FontWeight.Medium),
)
