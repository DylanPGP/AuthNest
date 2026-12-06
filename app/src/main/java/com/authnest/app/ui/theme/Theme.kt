package com.authnest.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.authnest.app.data.prefs.Accent
import com.authnest.app.data.prefs.Appearance
import com.authnest.app.data.prefs.ThemeMode

/** Status colours used for workflow runs and permission states. */
object StatusColors {
    val ok = Color(0xFF3FB950)
    val bad = Color(0xFFF85149)
    val warn = Color(0xFFE3A008)
    val info = Color(0xFF58A6FF)
    val neutral = Color(0xFF8B949E)
}

// Near-black surfaces, quiet borders and a single warm accent: the mood of the reference mockup,
// translated into our own palette instead of copying it.
private fun darkScheme(accent: Color): ColorScheme {
    val bg = Color(0xFF0A0A0B)
    return darkColorScheme(
        primary = accent,
        onPrimary = Color(0xFF111111),
        primaryContainer = lerp(bg, accent, 0.22f),
        onPrimaryContainer = Color(0xFFF4F4F5),
        secondary = Color(0xFFB4B4BC),
        onSecondary = Color(0xFF111111),
        secondaryContainer = Color(0xFF26262B),
        onSecondaryContainer = Color(0xFFF2F2F3),
        background = bg,
        onBackground = Color(0xFFF2F2F3),
        surface = bg,
        onSurface = Color(0xFFF2F2F3),
        surfaceVariant = Color(0xFF222226),
        onSurfaceVariant = Color(0xFF9D9DA6),
        surfaceContainerLowest = Color(0xFF070708),
        surfaceContainerLow = Color(0xFF111113),
        surfaceContainer = Color(0xFF151517),
        surfaceContainerHigh = Color(0xFF1C1C1F),
        surfaceContainerHighest = Color(0xFF232327),
        outline = Color(0xFF4A4A52),
        outlineVariant = Color(0xFF2A2A2F),
        error = Color(0xFFFF6B6B),
        onError = Color(0xFF1A0000)
    )
}

private fun lightScheme(accent: Color): ColorScheme {
    val bg = Color(0xFFF6F6F4)
    return lightColorScheme(
        primary = accent,
        onPrimary = Color.White,
        primaryContainer = lerp(bg, accent, 0.18f),
        onPrimaryContainer = Color(0xFF1A1A1A),
        secondary = Color(0xFF55555C),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE6E6E3),
        onSecondaryContainer = Color(0xFF1A1A1A),
        background = bg,
        onBackground = Color(0xFF151517),
        surface = bg,
        onSurface = Color(0xFF151517),
        surfaceVariant = Color(0xFFE9E9E6),
        onSurfaceVariant = Color(0xFF63636B),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFAFAF9),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFF0F0EE),
        surfaceContainerHighest = Color(0xFFE8E8E5),
        outline = Color(0xFF8A8A92),
        outlineVariant = Color(0xFFDADAD6),
        error = Color(0xFFC62828),
        onError = Color.White
    )
}

private val AuthNestTypography = Typography(
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

private val AuthNestShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun AuthNestTheme(appearance: Appearance, applySystemBars: Boolean = true, content: @Composable () -> Unit) {
    val dark = when (appearance.mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val accent = Color(if (dark) appearance.accent.dark else appearance.accent.light)
    val scheme = if (dark) darkScheme(accent) else lightScheme(accent)

    if (applySystemBars) {
        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? Activity)?.window
                if (window != null) {
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
            }
        }
    }
    MaterialTheme(colorScheme = scheme, typography = AuthNestTypography, shapes = AuthNestShapes, content = content)
}
