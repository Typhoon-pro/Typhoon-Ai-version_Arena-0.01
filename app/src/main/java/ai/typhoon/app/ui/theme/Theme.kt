package ai.typhoon.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Extra semantic colours Material 3 has no slot for. */
data class TyphoonExtraColors(
    val orbCore: Color,
    val orbGlow: Color,
    val orbEye: Color,
    val glassFill: Color,
    val glassStroke: Color,
    val success: Color,
    val warning: Color,
    val fieldSurface: Color,
)

val LocalTyphoonExtraColors = staticCompositionLocalOf {
    TyphoonExtraColors(
        orbCore = TyphoonColors.Cyclone400,
        orbGlow = TyphoonColors.Cyclone500,
        orbEye = TyphoonColors.Amber400,
        glassFill = TyphoonColors.GlassFill,
        glassStroke = TyphoonColors.GlassStroke,
        success = TyphoonColors.Success,
        warning = TyphoonColors.Warning,
        fieldSurface = TyphoonColors.Storm700,
    )
}

private val DarkScheme = darkColorScheme(
    primary = TyphoonColors.Cyclone300,
    onPrimary = TyphoonColors.Storm950,
    primaryContainer = TyphoonColors.Cyclone600,
    onPrimaryContainer = TyphoonColors.Mist100,
    secondary = TyphoonColors.Amber400,
    onSecondary = TyphoonColors.Storm950,
    secondaryContainer = TyphoonColors.Storm600,
    onSecondaryContainer = TyphoonColors.Amber300,
    tertiary = TyphoonColors.Aurora400,
    onTertiary = TyphoonColors.Storm950,
    background = TyphoonColors.Storm900,
    onBackground = TyphoonColors.Mist100,
    surface = TyphoonColors.Storm850,
    onSurface = TyphoonColors.Mist100,
    surfaceVariant = TyphoonColors.Storm700,
    onSurfaceVariant = TyphoonColors.Mist300,
    surfaceContainerLowest = TyphoonColors.Storm950,
    surfaceContainerLow = TyphoonColors.Storm900,
    surfaceContainer = TyphoonColors.Storm850,
    surfaceContainerHigh = TyphoonColors.Storm800,
    surfaceContainerHighest = TyphoonColors.Storm700,
    outline = TyphoonColors.Mist500,
    outlineVariant = TyphoonColors.Storm600,
    error = TyphoonColors.Error,
    onError = TyphoonColors.Storm950,
)

@Composable
fun TyphoonTheme(
    themeMode: String = "dark",
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && darkTheme ->
            dynamicDarkColorScheme(context)
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !darkTheme ->
            dynamicLightColorScheme(context)
        darkTheme -> DarkScheme
        else -> lightColorScheme(
            primary = TyphoonColors.Cyclone500,
            onPrimary = Color.White,
            secondary = TyphoonColors.Amber500,
            background = Color(0xFFF4F8FC),
            onBackground = TyphoonColors.Storm900,
            surface = Color.White,
            onSurface = TyphoonColors.Storm900,
        )
    }

    val extras = if (darkTheme) {
        TyphoonExtraColors(
            orbCore = TyphoonColors.Cyclone400,
            orbGlow = TyphoonColors.Cyclone500,
            orbEye = TyphoonColors.Amber400,
            glassFill = TyphoonColors.GlassFill,
            glassStroke = TyphoonColors.GlassStroke,
            success = TyphoonColors.Success,
            warning = TyphoonColors.Warning,
            fieldSurface = TyphoonColors.Storm700,
        )
    } else {
        TyphoonExtraColors(
            orbCore = TyphoonColors.Cyclone500,
            orbGlow = TyphoonColors.Cyclone600,
            orbEye = TyphoonColors.Amber500,
            glassFill = Color(0x0D0A1322),
            glassStroke = Color(0x1A0A1322),
            success = Color(0xFF12855F),
            warning = Color(0xFF9A6200),
            fieldSurface = Color(0xFFEDF3F9),
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalTyphoonExtraColors provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TyphoonTypography,
            shapes = TyphoonShapes,
            content = content,
        )
    }
}
