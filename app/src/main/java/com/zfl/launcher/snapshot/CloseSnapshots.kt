package com.zfl.launcher.snapshot

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.HardwareBuffer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.zfl.launcher.ui.theme.Tokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Purpose: the last screen of the app opened from a ZFL icon, for the close animation
 * ("Close: app's last screen" in Animation tuning). AppLaunchOverlay draws [frame] as the card that
 * shrinks into the icon, fading into the icon between the close colour points.
 * Invocation (main thread only): AppLaunchTransitions calls [begin] when Home is left for an app
 * it launched, [freeze] when Home resumes, [clear] when the card is done or a new tap starts.
 * [CloseSnapshotService] calls [attach]/[detach] and [windowChanged].
 * Contract:
 *  - Captures every Tokens.AppCloseSnapshotIntervalMs (Android allows one every 333 ms) while the
 *    launched app is in front; only the newest picture is kept, in memory.
 *  - Stops as soon as a launcher / recents window comes in front (the home gesture or button), so
 *    the kept picture is from before the app started leaving. Home resuming also stops it.
 *  - A failed capture (secure window, too soon, service gone) keeps the previous picture; with no
 *    picture the close card uses the app colour as before.
 * Diagnostics: preview builds (package ending ".preview") send one status line per close to the
 * box log (imelog/zfl-snapshot): counts and failure codes only, never the picture.
 * Verification: on-device only; the returned frame's age is in the diagnostics line.
 */
object CloseSnapshots {
    private val connectedState = MutableStateFlow(false)
    /** The accessibility service is turned on and connected. */
    val connected: StateFlow<Boolean> = connectedState

    /** Newest picture of the launched app; Compose state so the close card redraws with it. */
    var frame: ImageBitmap? by mutableStateOf(null)
        private set

    @Volatile private var service: CloseSnapshotService? = null
    private var appContext: Context? = null
    private var homePackages: Set<String> = emptySet()
    private val main = Handler(Looper.getMainLooper())
    private var target: String? = null
    private var capturing = false
    private var frameBitmap: Bitmap? = null
    private var frameBuffer: HardwareBuffer? = null
    private var frameAt = 0L
    private var shots = 0
    private val failures = sortedMapOf<Int, Int>()
    private var stopReason = ""
    private val tick = Runnable { capture() }

    internal fun attach(service: CloseSnapshotService): Unit {
        this.service = service
        appContext = service.applicationContext
        homePackages = homePackages(service)
        connectedState.value = true
    }

    internal fun detach(service: CloseSnapshotService): Unit {
        if (this.service !== service) return
        this.service = null
        connectedState.value = false
        freeze("service off")
    }

    /** Start capturing [packageName], the app just opened from a ZFL icon. Repeat calls are ignored. */
    fun begin(packageName: String?): Unit {
        if (packageName == null || service == null) return
        if (capturing && target == packageName) return
        clear()
        target = packageName
        capturing = true
        shots = 0
        failures.clear()
        stopReason = ""
        main.post(tick)
    }

    /** A window of [packageName] came in front: a launcher or recents means the app is leaving. */
    internal fun windowChanged(packageName: CharSequence?): Unit {
        val name = packageName?.toString() ?: return
        main.post { if (capturing && name != target && name in homePackages) freeze("home window $name") }
    }

    /** Stop capturing and keep the newest picture for the close card. */
    fun freeze(reason: String): Unit {
        if (!capturing) return
        capturing = false
        main.removeCallbacks(tick)
        stopReason = reason
        report()
    }

    /** Drop the picture (close card finished, new tap, or option off). */
    fun clear(): Unit {
        capturing = false
        main.removeCallbacks(tick)
        // Only drop the references: the last drawn frame may still use this picture on the render
        // thread, so it is left to the garbage collector (older frames are freed while capturing,
        // when the card is not drawing them).
        frame = null
        frameBitmap = null
        frameBuffer = null
        target = null
    }

    private fun capture() {
        if (!capturing) return
        val service = service ?: return freeze("service off")
        service.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            service.mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val buffer = result.hardwareBuffer
                    val bitmap = if (capturing) Bitmap.wrapHardwareBuffer(buffer, result.colorSpace) else null
                    if (bitmap == null) {
                        buffer.close()
                        if (capturing) failures.merge(-1, 1, { a, b -> a + b })
                        return
                    }
                    val oldBitmap = frameBitmap
                    val oldBuffer = frameBuffer
                    frameBitmap = bitmap
                    frameBuffer = buffer
                    frame = bitmap.asImageBitmap()
                    frameAt = SystemClock.uptimeMillis()
                    shots++
                    oldBitmap?.recycle()
                    oldBuffer?.close()
                }

                override fun onFailure(errorCode: Int) {
                    failures.merge(errorCode, 1, { a, b -> a + b })
                }
            },
        )
        main.postDelayed(tick, Tokens.AppCloseSnapshotIntervalMs)
    }

    private fun homePackages(context: Context): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val found = context.packageManager.queryIntentActivities(home, PackageManager.MATCH_ALL)
            .mapNotNull { it.activityInfo?.packageName }
        return (found + context.packageName).toSet()
    }

    private val sending = AtomicBoolean(false)

    /** Preview builds only: one status line per close to the box log; dropped if one is still sending. */
    private fun report() {
        val context = appContext ?: return
        if (!context.packageName.endsWith(".preview")) return
        val age = if (frame != null) SystemClock.uptimeMillis() - frameAt else -1
        val line = "close-snapshot app=$target shots=$shots failures=$failures stop=\"$stopReason\" frameAgeMs=$age"
        if (!sending.compareAndSet(false, true)) return
        Thread {
            runCatching {
                val connection = URL(Tokens.AppCloseSnapshotLogUrl).openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.setRequestProperty("X-Device", android.os.Build.MODEL)
                connection.outputStream.use { it.write((line + "\n").toByteArray()) }
                connection.responseCode
                connection.disconnect()
            }
            sending.set(false)
        }.start()
    }
}
