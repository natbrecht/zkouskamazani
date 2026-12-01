package com.nathan.blursweep.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Deep Obsidian / Jet Black Backgrounds (from FastPushApp & gymfoodapp)
val BgObsidian = Color(0xFF000000)
val DarkBackground = Color(0xFF050507)
val CardSurface = Color(0xFF0C0A05)
val DarkSurfaceElevated = Color(0xFF15120A)
val DarkButtonBackground = Color(0xFF0A0905)
val CardSelected = Color(0xFF1E1707)
val DarkCardBorder = Color(0xFF2B2311)

// Rich Gold Palette (from FastPushApp Loaders & gymfoodapp)
val GoldLight = Color(0xFFFFF3B0)
val GoldMain = Color(0xFFFFD700)
val GoldDeep = Color(0xFFE6B422)
val GoldDark = Color(0xFFB8860B)
val GoldColors = listOf(GoldLight, GoldMain, GoldDeep, GoldDark)

val GoldGradientStart = Color(0xFFFFE66D)
val GoldGradientMid = Color(0xFFFFC000)
val GoldGradientEnd = Color(0xFFD49700)

val GoldBorderBrush = Brush.linearGradient(
  colors = listOf(GoldGradientStart, GoldGradientMid, GoldGradientEnd, GoldGradientStart),
)

val GoldSubtleBorderBrush = Brush.linearGradient(
  colors = listOf(
    GoldGradientStart.copy(alpha = 0.65f),
    GoldGradientMid.copy(alpha = 0.35f),
    GoldGradientEnd.copy(alpha = 0.65f),
  ),
)

val GoldHorizontalBrush = Brush.horizontalGradient(GoldColors)
val GoldLinearBrush = Brush.linearGradient(GoldColors)

// Text & Accent Colors
val TextCream = Color(0xFFFFF9E6)
val TextGold = Color(0xFFFFD54F)
val TextMuted = Color(0xFFA69363)
val TextDim = Color(0xFF6B5D3B)
val TextOnGold = Color(0xFF0A0802)

val AccentRed = Color(0xFFEF4444)
val AccentRedBorder = Brush.linearGradient(
  colors = listOf(Color(0xFFFF7A7A), Color(0xFFEF4444), Color(0xFFB91C1C)),
)
