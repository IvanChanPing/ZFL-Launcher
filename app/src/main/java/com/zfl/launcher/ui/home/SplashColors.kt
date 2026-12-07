package com.zfl.launcher.ui.home

import android.content.Context
import android.graphics.drawable.ColorDrawable
import androidx.annotation.StyleableRes
import androidx.compose.ui.graphics.Color
import com.zfl.launcher.data.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Purpose: the background colour Android will paint behind an app's own splash screen, so the
 * app card (AppLaunchOverlay) is already that colour when the app's splash appears over it.
 * Invocation: RegisterAppLaunchSource resolves it off the main thread for each visible icon;
 * AppLaunchTransitions.start reads the result. Tap time never does I/O.
 * Contract (same order as the platform's starting window): the launched activity's theme
 * (`ActivityInfo.themeResource`, falling back to the application theme) ->
 * `android:windowSplashScreenBackground` if opaque -> else `android:windowBackground` if it is an
 * opaque plain colour -> else null, and the caller uses Tokens.AppCardColor. Image/gradient
 * window backgrounds are not sampled. Keyed by component, user, app version and night mode.
 * Needs package visibility (QUERY_ALL_PACKAGES, already declared); any failure returns null.
 * Verification: needs a device; host tests cannot resolve another app's theme.
 */
internal object SplashColors {
    // Ascending attribute ids, as obtainStyledAttributes requires; the indices below match it.
    @StyleableRes private val ATTRS = intArrayOf(android.R.attr.windowBackground, android.R.attr.windowSplashScreenBackground)
    @StyleableRes private const val WINDOW_BACKGROUND = 0
    @StyleableRes private const val SPLASH_BACKGROUND = 1
    private const val NONE = 0
    private val cache = ConcurrentHashMap<String, Int>()

    suspend fun resolve(context: Context, app: AppInfo, nightMode: Int): Color? {
        val key = "${app.component.flattenToString()}|${app.user.hashCode()}|${app.iconVersion}|$nightMode"
        val argb = cache[key] ?: withContext(Dispatchers.IO) { read(context, app) }.also { cache[key] = it }
        return if (argb == NONE) null else Color(argb)
    }

    private fun read(context: Context, app: AppInfo): Int = runCatching {
        val activity = app.info.activityInfo
        val target = context.createPackageContext(activity.packageName, 0)
        target.setTheme(activity.themeResource)
        val values = target.obtainStyledAttributes(ATTRS)
        try {
            val splash = values.getColor(SPLASH_BACKGROUND, NONE)
            if (opaque(splash)) return@runCatching splash
            val window = values.getDrawable(WINDOW_BACKGROUND)
            if (window is ColorDrawable && window.alpha == 255 && opaque(window.color)) window.color else NONE
        } finally {
            values.recycle()
        }
    }.getOrDefault(NONE)

    private fun opaque(argb: Int) = argb ushr 24 == 0xFF
}
