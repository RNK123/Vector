package org.matrix.vector.manager.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.matrix.vector.manager.di.ServiceLocator
import org.matrix.vector.ui.theme.SeedScheme
import org.matrix.vector.ui.theme.ThemeMode
import org.matrix.vector.ui.theme.toAmoled

@Composable
fun VectorTheme(content: @Composable () -> Unit) {
    val settings = ServiceLocator.settings
    val modeKey by settings.themeMode.collectAsStateWithLifecycle()
    val dynamicRequested by settings.dynamicColor.collectAsStateWithLifecycle()
    val amoled by settings.amoledBlack.collectAsStateWithLifecycle()
    val seed by settings.seedColor.collectAsStateWithLifecycle()

    val dark =
        when (ThemeMode.from(modeKey)) {
            ThemeMode.System -> isSystemInDarkTheme()
            ThemeMode.Light -> false
            ThemeMode.Dark -> true
        }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    val context = LocalContext.current
    // Dynamic colour is this app's default; the seed below applies before Android 12, or whenever
    // the user would rather choose the colour themselves than inherit their wallpaper's.
    val dynamic = dynamicRequested && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var scheme =
        when {
            dynamic && dark -> dynamicDarkColorScheme(context)
            dynamic -> dynamicLightColorScheme(context)
            else -> remember(seed, dark) { SeedScheme.of(seed, dark) }
        }
    if (dark && amoled) scheme = scheme.toAmoled()

    MaterialExpressiveTheme(
        colorScheme = scheme,
        // The expressive motion scheme is what makes a state change feel caused rather than
        // scheduled. It drives the status indicator's shape morph and the nav transitions.
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
