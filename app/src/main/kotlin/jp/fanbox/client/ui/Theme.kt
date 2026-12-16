// Adapted from PiPixiv composeApp/theme/Theme.kt for Android system colours and Fanbox preferences.
package jp.fanbox.client.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import jp.fanbox.client.Preferences

private fun TextStyle.readableLines(preset: LineBreak): TextStyle = copy(
    lineBreak = preset.copy(strictness = LineBreak.Strictness.Strict, wordBreak = LineBreak.WordBreak.Phrase),
)

internal val wallpaperColorsAvailable: Boolean get() = Build.VERSION.SDK_INT >= 31

internal enum class AccentColor(
    val id: String,
    val label: String,
    val lightPrimary: Color,
    val darkPrimary: Color,
    private val pale: Color,
    private val deep: Color,
) {
    Blue("blue", "ブルー", Color(0xFF244EA0), Color(0xFFB2C5FF), Color(0xFFE0E8FF), Color(0xFF183975)),
    Violet("violet", "パープル", Color(0xFF624195), Color(0xFFD5BCFF), Color(0xFFEEE1FF), Color(0xFF482D72)),
    Green("green", "グリーン", Color(0xFF216647), Color(0xFF92D8B0), Color(0xFFC3F2D6), Color(0xFF174A33)),
    Rose("rose", "ローズ", Color(0xFF96405F), Color(0xFFFFB0C8), Color(0xFFFFDCE6), Color(0xFF722842)),
    Amber("amber", "アンバー", Color(0xFF795211), Color(0xFFFFC880), Color(0xFFFFE5BB), Color(0xFF5B3A06));

    fun applyTo(base: ColorScheme, dark: Boolean): ColorScheme {
        val main = if (dark) darkPrimary else lightPrimary
        val onMain = if (dark) Color(0xFF13151C) else Color.White
        val container = if (dark) deep else pale
        val onContainer = if (dark) pale else deep
        return base.copy(
            primary = main,
            onPrimary = onMain,
            primaryContainer = container,
            onPrimaryContainer = onContainer,
            inversePrimary = if (dark) lightPrimary else darkPrimary,
            secondary = lerp(main, base.onSurfaceVariant, 0.4f),
            onSecondary = onMain,
            secondaryContainer = lerp(container, base.surfaceContainerHigh, 0.22f),
            onSecondaryContainer = onContainer,
            surfaceTint = main,
        )
    }

    companion object {
        fun fromId(id: String): AccentColor = entries.firstOrNull { it.id == id } ?: Blue
    }
}

private val ClientTypography = Typography().run {
    copy(
        displayLarge = displayLarge.readableLines(LineBreak.Heading),
        displayMedium = displayMedium.readableLines(LineBreak.Heading),
        displaySmall = displaySmall.readableLines(LineBreak.Heading),
        headlineLarge = headlineLarge.readableLines(LineBreak.Heading),
        headlineMedium = headlineMedium.readableLines(LineBreak.Heading),
        headlineSmall = headlineSmall.readableLines(LineBreak.Heading),
        titleLarge = titleLarge.readableLines(LineBreak.Heading),
        titleMedium = titleMedium.readableLines(LineBreak.Heading),
        titleSmall = titleSmall.readableLines(LineBreak.Heading),
        bodyLarge = bodyLarge.readableLines(LineBreak.Paragraph),
        bodyMedium = bodyMedium.readableLines(LineBreak.Paragraph),
        bodySmall = bodySmall.readableLines(LineBreak.Paragraph),
        labelLarge = labelLarge.readableLines(LineBreak.Heading),
        labelMedium = labelMedium.readableLines(LineBreak.Heading),
        labelSmall = labelSmall.readableLines(LineBreak.Heading),
    )
}

@Composable
internal fun ClientTheme(preferences: Preferences, content: @Composable () -> Unit) {
    val dark = when (preferences.theme) {
        "light" -> false
        "dark", "black" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colors = if (preferences.dynamicColor && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        val base = if (dark) darkColorScheme() else expressiveLightColorScheme()
        AccentColor.fromId(preferences.accentColor).applyTo(base, dark)
    }
    MaterialExpressiveTheme(
        colorScheme = if (preferences.theme == "black") colors.copy(surface = Color.Black, background = Color.Black) else colors,
        motionScheme = MotionScheme.expressive(),
        typography = ClientTypography,
        content = content,
    )
}

