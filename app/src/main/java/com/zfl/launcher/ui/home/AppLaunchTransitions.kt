package com.zfl.launcher.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import com.zfl.launcher.data.AppEntry
import com.zfl.launcher.data.AppInfo
import com.zfl.launcher.data.HomeEntry
import com.zfl.launcher.settings.LocalSettingsState
import com.zfl.launcher.ui.icon.LocalIconLoader
import com.zfl.launcher.ui.library.WindowBounds
import kotlin.math.abs

internal val LocalAppLaunchTransitions = staticCompositionLocalOf<AppLaunchTransitions?> { null }

internal class AppLaunchSource(val bounds: WindowBounds) {
    var app: AppInfo? = null
    var enabled: Boolean = false
    var corner: Float = 0f
    var artwork: () -> ImageBitmap? = { null }
}

internal data class AppLaunchRequest(
    val source: AppLaunchSource,
    val bounds: Rect,
    val image: ImageBitmap,
    val launch: () -> Boolean,
)

/**
 * Purpose: connect existing Compose icons to one launcher-owned card, without View snapshots.
 * Invocation: MainActivity.launch and lifecycle; HomeIcon registers geometry and cached artwork.
 * Contract: Activity-owned/main-thread only. Identity includes profile and exact tapped bounds.
 * New taps replace pending animation; a generation gate dispatches the latest request once.
 * Search/library/widget sources use the ordinary launch route. No decode, I/O or frame suppression.
 * Verification: state logic has host tests; Android rendering and performance acceptance pending.
 * Visual: the styled icon grows in a ZFL-colored card; Home remains drawn below it at all times.
 */
internal class AppLaunchTransitions {
    val sources: MutableSet<AppLaunchSource> = linkedSetOf()
    val rootBounds: WindowBounds = WindowBounds()
    private val sequence = AppLaunchSequence()
    var stage: AppLaunchStage by mutableStateOf(sequence.stage)
        private set
    var request: AppLaunchRequest? by mutableStateOf(null)
        private set

    fun start(app: AppInfo, bounds: Rect, launch: () -> Boolean): Boolean {
        val source = sources.firstOrNull {
            it.enabled && it.app?.key == app.key && sameBounds(it.bounds.current(), bounds)
        } ?: return false
        if (!visible(bounds)) return false
        val image = source.artwork() ?: return false
        sequence.begin()
        request = AppLaunchRequest(source, bounds, image, launch)
        publish()
        return true
    }

    fun dispatch(token: Long) {
        val pending = request ?: return
        if (!sequence.dispatch(token)) return
        // Publish before the platform launch: onPause must observe a dispatched request.
        publish()
        if (!pending.launch()) finish(token)
    }

    fun pause() { sequence.pause(); publish() }
    fun resume() { sequence.resume(); publish() }
    fun finish(token: Long) { sequence.finish(token); publish() }
    fun reset() { sequence.reset(); publish() }

    fun dispose() { reset(); sources.clear() }

    fun returnBounds(): Rect? {
        val source = request?.source ?: return null
        if (source !in sources || !source.enabled) return null
        return source.bounds.current().takeIf(::visible)
    }

    private fun publish() {
        stage = sequence.stage
        if (stage.phase == AppLaunchPhase.Idle) request = null
    }

    private fun visible(bounds: Rect): Boolean {
        val root = rootBounds.current()
        return bounds.width > 0f && bounds.height > 0f && root.width > 0f && root.height > 0f &&
            root.contains(bounds.topLeft) && root.contains(bounds.center)
    }

    private fun sameBounds(a: Rect, b: Rect): Boolean =
        abs(a.left - b.left) < 1f && abs(a.top - b.top) < 1f &&
            abs(a.right - b.right) < 1f && abs(a.bottom - b.bottom) < 1f
}

/**
 * Purpose: register an existing icon; add no layout, nested composition or bitmap capture.
 * Invocation: HomeIcon for workspace/dock/folder, including its existing hidden/edit-mode state.
 * Contract: composition disposal removes this exact source. Cache reads use the area's icon size;
 * missing artwork leaves launch to MainActivity's original route. Previews have no host.
 * Verification: source/parse checks; device interaction pending. Visual: registration draws nothing.
 */
@Composable
internal fun RegisterAppLaunchSource(entry: HomeEntry, slot: IconSlot, bounds: WindowBounds, enabled: Boolean) {
    val host = LocalAppLaunchTransitions.current ?: return
    val loader = LocalIconLoader.current
    val app = (entry as? AppEntry)?.app
    val sizePx = with(LocalDensity.current) { slot.iconSize.roundToPx() }.coerceAtLeast(1)
    val corner = LocalSettingsState.current.iconCorner
    val source = remember(host, entry.id, bounds) { AppLaunchSource(bounds) }
    SideEffect {
        source.app = app
        source.enabled = enabled && app != null
        source.corner = corner
        source.artwork = { app?.let { loader.cached(it, sizePx) } }
    }
    DisposableEffect(host, source) {
        host.sources.add(source)
        onDispose { host.sources.remove(source) }
    }
}
