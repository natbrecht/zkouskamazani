package com.nathan.blursweep.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val GoldenBlackScheme = darkColorScheme(
  primary = GoldMain,
  onPrimary = TextOnGold,
  primaryContainer = CardSelected,
  onPrimaryContainer = GoldLight,
  secondary = GoldDeep,
  onSecondary = TextOnGold,
  background = BgObsidian,
  onBackground = TextCream,
  surface = CardSurface,
  onSurface = TextCream,
  surfaceVariant = DarkSurfaceElevated,
  onSurfaceVariant = TextMuted,
  outline = DarkCardBorder,
  error = AccentRed,
)

@Composable
fun BlurSweepTheme(
  content: @Composable () -> Unit,
) {
  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        runCatching {
          WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
          }
        }
      }
    }
  }

  MaterialTheme(
    colorScheme = GoldenBlackScheme,
    typography = Typography,
    content = content,
  )
}
