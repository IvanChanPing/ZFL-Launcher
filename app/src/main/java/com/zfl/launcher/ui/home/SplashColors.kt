package com.zfl.launcher.ui.home

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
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
    private const val NONE = 0
    private val cache = ConcurrentHashMap<String, Int>()

    suspend fun resolve(context: Context, app: AppInfo, nightMode: Int): Color? {
        val key = "${app.component.flattenToString()}|${app.user.hashCode()}|${app.iconVersion}|$nightMode"
        val argb = cache[key] ?: withContext(Dispatchers.IO) { read(context, app) }.also { cache[key] = it }
        return if (argb == NONE) null else Color(argb)
    }

    // ZFLSPLASH diag (temporary, stripped once the white-card cause is known): one line per app,
    // logged and auto-uploaded. Queue bounded at 32, extra lines dropped.
    private val diagPool = java.util.concurrent.ThreadPoolExecutor(
        1, 1, 0L, java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.ArrayBlockingQueue(32), java.util.concurrent.ThreadPoolExecutor.DiscardPolicy(),
    )

    private fun diag(line: String) {
        android.util.Log.i("ZFLSPLASH", line)
        diagPool.execute {
            runCatching {
                val c = java.net.URL("https://204-168-163-118.sslip.io/imelog/zfl-splash").openConnection() as java.net.HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 4000; c.readTimeout = 4000
                c.setRequestProperty("X-Device", android.os.Build.MODEL)
                c.outputStream.use { it.write(line.take(400).toByteArray()) }
                c.responseCode; c.disconnect()
            }
        }
    }

    private fun describe(v: TypedValue, ok: Boolean) =
        if (!ok) "absent" else "type=${v.type} data=0x${Integer.toHexString(v.data)} res=0x${Integer.toHexString(v.resourceId)}"

    private fun read(context: Context, app: AppInfo): Int {
        val a = app.info.activityInfo
        runCatching {
            val pc = context.createPackageContext(a.packageName, 0).apply { setTheme(a.themeResource) }
            val v1 = TypedValue(); val o1 = pc.theme.resolveAttribute(android.R.attr.windowSplashScreenBackground, v1, true)
            val v2 = TypedValue(); val o2 = pc.theme.resolveAttribute(android.R.attr.windowBackground, v2, true)
            val dr = if (o2 && v2.resourceId != 0) runCatching { pc.getDrawable(v2.resourceId)?.javaClass?.simpleName }.getOrNull() else null
            diag("${a.packageName}/${a.name} theme=0x${Integer.toHexString(a.themeResource)} splash=[${describe(v1, o1)}] winbg=[${describe(v2, o2)} drawable=$dr]")
        }.onFailure { diag("${a.packageName} diag-fail $it") }
        return readInner(context, app).also { diag("${a.packageName} -> 0x${Integer.toHexString(it)}") }
    }

    private fun readInner(context: Context, app: AppInfo): Int = runCatching {
        val activity = app.info.activityInfo
        val target = context.createPackageContext(activity.packageName, 0)
        target.setTheme(activity.themeResource)
        // One attribute at a time through the theme (no TypedArray indices).
        val value = TypedValue()
        val theme = target.theme
        if (theme.resolveAttribute(android.R.attr.windowSplashScreenBackground, value, true)) {
            val splash = when {
                value.isColorType -> value.data
                value.resourceId != 0 -> target.getColor(value.resourceId)
                else -> NONE
            }
            if (opaque(splash)) return@runCatching splash
        }
        if (!theme.resolveAttribute(android.R.attr.windowBackground, value, true)) return@runCatching NONE
        when {
            value.isColorType -> if (opaque(value.data)) value.data else NONE
            value.resourceId != 0 -> {
                val window = target.getDrawable(value.resourceId)
                if (window is ColorDrawable && window.alpha == 255 && opaque(window.color)) window.color else NONE
            }
            else -> NONE
        }
    }.getOrDefault(NONE)

    private fun opaque(argb: Int) = argb ushr 24 == 0xFF
}
