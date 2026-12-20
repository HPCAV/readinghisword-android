package com.readinghisword.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

// The brand fonts (Cormorant Garamond, Source Serif 4, Inter; OFL) get bundled in the design-system step.
// Until then: system serif for display and reading text, system sans for the interface.
val DisplayFamily: FontFamily = FontFamily.Serif
val ReadingFamily: FontFamily = FontFamily.Serif
val UiFamily: FontFamily = FontFamily.SansSerif

private val base = Typography()

val RhwTypography = Typography(
    displaySmall = base.displaySmall.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    headlineMedium = base.headlineMedium.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontFamily = UiFamily),
    bodyLarge = base.bodyLarge.copy(fontFamily = ReadingFamily),
    bodyMedium = base.bodyMedium.copy(fontFamily = UiFamily),
    labelLarge = base.labelLarge.copy(fontFamily = UiFamily),
    labelMedium = base.labelMedium.copy(fontFamily = UiFamily),
)
