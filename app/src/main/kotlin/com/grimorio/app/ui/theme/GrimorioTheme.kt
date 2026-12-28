package com.grimorio.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.grimorio.core.preferences.ThemeMode
import com.grimorio.core.preferences.UserPreferences

/** Preferenze correnti, leggibili da qualunque schermata (es. toggle colori da copertina). */
val LocalUserPreferences = compositionLocalOf { UserPreferences() }

/** Tema scuro effettivo dopo aver risolto Sistema/Chiaro/Scuro. */
val LocalIsDarkTheme = compositionLocalOf { false }

/** Accessor rapido ai token estesi del design system Grimorio. */
object GrimorioTheme {
    val extendedColors: GrimorioExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalGrimorioExtendedColors.current
}

@Composable
fun resolveDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

val dynamicColorSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GrimorioExpressiveTheme(
    preferences: UserPreferences = UserPreferences(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val darkTheme = resolveDarkTheme(preferences.themeMode)
    val reduceMotion = preferences.isMotionReduced || rememberSystemAnimationsDisabled()

    val colorScheme = remember(
        preferences.useDynamicColor,
        preferences.palette,
        preferences.highContrast,
        preferences.amoledBlack,
        darkTheme,
        context,
    ) {
        if (preferences.useDynamicColor && dynamicColorSupported) {
            val dynamic = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            val amoled = if (darkTheme && preferences.amoledBlack) dynamic.withAmoledSurfaces() else dynamic
            if (preferences.highContrast) amoled.withHighContrast(darkTheme) else amoled
        } else {
            GrimorioColorSchemes.build(
                palette = preferences.palette,
                dark = darkTheme,
                highContrast = preferences.highContrast,
                amoled = preferences.amoledBlack,
            )
        }
    }

    val extendedColors = remember(
        colorScheme,
        darkTheme,
        preferences.amoledBlack,
        preferences.useDynamicColor,
        preferences.palette,
    ) {
        buildGrimorioExtendedColors(
            colorScheme = colorScheme,
            dark = darkTheme,
            amoled = preferences.amoledBlack,
            isDefaultIndacoPalette = isIndacoStaticScheme(
                useDynamicColor = preferences.useDynamicColor,
                dynamicSupported = dynamicColorSupported,
                palette = preferences.palette,
            ),
        )
    }

    val typography = remember(preferences.accessibleFont, preferences.uiTextScale) {
        val base = if (preferences.accessibleFont) GrimorioTypography.asAccessible() else GrimorioTypography
        base.scaledBy(preferences.uiTextScale.factor)
    }

    CompositionLocalProvider(
        LocalUserPreferences provides preferences,
        LocalIsDarkTheme provides darkTheme,
        LocalReduceMotion provides reduceMotion,
        LocalGrimorioExtendedColors provides extendedColors,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            shapes = GrimorioExpressiveShapes,
            typography = typography,
            motionScheme = if (reduceMotion) ReducedMotionScheme else MotionScheme.expressive(),
            content = content,
        )
    }
}
