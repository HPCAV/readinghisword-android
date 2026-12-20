package com.readinghisword.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.readinghisword.app.R

// The brand fonts (docs/kit/01-PRODUCT-BRIEF.md, Brand), bundled under the SIL OFL 1.1 (NOTICE). They are subset
// to Latin, Vietnamese, Cyrillic and Greek (tools/fonts/make-fonts.sh): other scripts (Hebrew, Arabic, Devanagari,
// CJK...) fall back per character to the system's Noto fonts.

/** Display headings: Cormorant Garamond SemiBold. */
val DisplayFamily: FontFamily = FontFamily(
    Font(R.font.cormorant_garamond_semibold, FontWeight.SemiBold),
)

/** Reading text (verses, outlines): Source Serif 4. */
val ReadingFamily: FontFamily = FontFamily(
    Font(R.font.source_serif_4_regular, FontWeight.Normal),
    Font(R.font.source_serif_4_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.source_serif_4_semibold, FontWeight.SemiBold),
    Font(R.font.source_serif_4_bold, FontWeight.Bold),
)

/** Interface: Inter. */
val UiFamily: FontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

private val base = Typography()

val RhwTypography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    displayMedium = base.displayMedium.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    displaySmall = base.displaySmall.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    headlineLarge = base.headlineLarge.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    headlineMedium = base.headlineMedium.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontFamily = UiFamily, fontWeight = FontWeight.Medium),
    titleSmall = base.titleSmall.copy(fontFamily = UiFamily, fontWeight = FontWeight.Medium),
    bodyLarge = base.bodyLarge.copy(fontFamily = ReadingFamily),
    bodyMedium = base.bodyMedium.copy(fontFamily = UiFamily),
    bodySmall = base.bodySmall.copy(fontFamily = UiFamily),
    labelLarge = base.labelLarge.copy(fontFamily = UiFamily, fontWeight = FontWeight.Medium),
    labelMedium = base.labelMedium.copy(fontFamily = UiFamily, fontWeight = FontWeight.Medium),
    labelSmall = base.labelSmall.copy(fontFamily = UiFamily, fontWeight = FontWeight.Medium),
)
