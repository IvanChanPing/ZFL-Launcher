package com.zfl.launcher.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.zfl.launcher.ui.theme.Tokens
import com.zfl.launcher.data.AppEntry
import com.zfl.launcher.data.AppInfo
import com.zfl.launcher.data.HomeEntry
import com.zfl.launcher.settings.LocalSettingsState
import com.zfl.launcher.ui.icon.LocalIconLoader
import com.zfl.launcher.ui.library.WindowBounds
import kotlin.math.abs

internal val LocalAppLaunchTransitions = staticCompositionLocalOf<AppLaunchTransitions?> { null }

/** Ring of the home-grid cell an icon sits in (LaunchGridCell); null outside the grid (dock). */
internal val LocalLaunchRing = staticCompositionLocalOf<Int?> { null }

internal class AppLaunchSource(val bounds: WindowBounds) {
    var app: AppInfo? = null
    var enabled: Boolean = false
    var corner: Float = 0f
    var artwork: () -> ImageBitmap? = { null }
    /** The app's own splash background (see SplashColors); null until resolved or if unknown. */
    var splash: Color? = null
    /** Home-grid ring of this icon; null for the dock. The return card follows this ring's curve. */
    var ring: Int? = null
}

internal data class AppLaunchRequest(
    val source: AppLaunchSource,
    val bounds: Rect,
    val image: ImageBitmap,
    val launch: () -> Boolean,
    /** Card fill at full screen: the app's splash background, else Tokens.AppCardColor. */
    val color: Color,
    /** Card fill on the icon: the icon's own edge colour, else [color]. */
    val iconColor: Color,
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

    /** Home window focus, from MainActivity.onWindowFocusChanged; the return waits for it. */
    var focused: Boolean = false
    /** True once the current return actually played (ZFL's own resume zoom stays off then). */
    var returnPlayed: Boolean = false
        private set

    /** Home-page grids that take part in the sibling fly-out / fly-in. */
    val scenes: MutableSet<LaunchGridScene> = linkedSetOf()
    var activeScene: LaunchGridScene? by mutableStateOf(null)
        private set
    private var gridMode by mutableStateOf(GridMotion.None)
    private var gridElapsed by mutableFloatStateOf(0f)
    private var gridDuration = 0

    /**
     * Purpose: one linear clock for the sibling icons, dock and (on return) the app card.
     * Invocation: AppLaunchOverlay, in parallel with the card (outward on open, inward on return).
     * Contract: picks the visible home grid; none visible = no sibling motion. Cancellation
     * (new tap, pause, rotation) always restores every cell. Reads happen in draw only.
     */
    suspend fun runGrid(outward: Boolean, onFrame: (elapsed: Float, maxRing: Int) -> Unit = { _, _ -> }) {
        val root = rootBounds.current()
        val scene = scenes.firstOrNull { val b = it.bounds.current(); b.width > 0f && root.contains(b.center) }
        if (scene == null && outward) return
        val maxRing = scene?.maxRing ?: 0
        gridDuration = LaunchMotion.sceneDuration(maxRing)
        val length = if (outward) LaunchMotion.OPEN_MS else gridDuration
        gridElapsed = 0f
        activeScene = scene
        if (scene != null) gridMode = if (outward) GridMotion.Out else GridMotion.In
        try {
            animate(0f, length.toFloat(), animationSpec = tween(length, easing = LinearEasing)) { value, _ ->
                gridElapsed = value
                onFrame(value, maxRing)
            }
        } finally {
            gridMode = GridMotion.None
            activeScene = null
        }
    }

    private fun gridTime(): Float = when (gridMode) {
        GridMotion.Out -> gridDuration * (1f - LaunchMotion.clamp(gridElapsed / LaunchMotion.OPEN_MS))
        else -> gridElapsed
    }

    /** Scale of one sibling icon about the grid anchor: 1 + (6 - ring) × remaining. */
    fun cellScale(ring: Int): Float {
        if (gridMode == GridMotion.None) return 1f
        val remaining = if (gridMode == GridMotion.Out && gridElapsed == 0f) 0f else LaunchMotion.remaining(ring, gridTime())
        return 1f + (6 - ring) * remaining
    }

    /** Inward, a ring is not drawn until its delay has passed. */
    fun cellAlpha(ring: Int): Float =
        if (gridMode == GridMotion.In && gridElapsed < LaunchMotion.delay(ring)) 0f else 1f

    /** Dock/page-pill drop: travel from its top to the bottom edge, after 300 ms. */
    fun stripOffset(groupTop: Float): Float {
        if (gridMode == GridMotion.None) return 0f
        val travel = (rootBounds.current().bottom - groupTop).coerceAtLeast(0f)
        return travel * LaunchMotion.stripRemaining(gridTime(), gridDuration)
    }

    fun start(app: AppInfo, bounds: Rect, launch: () -> Boolean): Boolean {
        val source = sources.firstOrNull {
            it.enabled && it.app?.key == app.key && sameBounds(it.bounds.current(), bounds)
        } ?: return false
        if (!visible(bounds)) return false
        val image = source.artwork() ?: return false
        sequence.begin()
        returnPlayed = false
        val splash = source.splash ?: Tokens.AppCardColor
        request = AppLaunchRequest(source, bounds, image, launch, splash, iconEdgeColor(image) ?: splash)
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

    fun markReturnPlayed() { returnPlayed = true }

    fun dispose() { reset(); sources.clear(); scenes.clear() }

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
internal fun RegisterAppLaunchSource(entry: HomeEntry, slot: IconSlot, bounds: WindowBounds, enabled: Boolean): Boolean {
    val host = LocalAppLaunchTransitions.current ?: return false
    val loader = LocalIconLoader.current
    val app = (entry as? AppEntry)?.app
    val sizePx = with(LocalDensity.current) { slot.iconSize.roundToPx() }.coerceAtLeast(1)
    val corner = LocalSettingsState.current.iconCorner
    val ring = LocalLaunchRing.current
    val source = remember(host, entry.id, bounds) { AppLaunchSource(bounds) }
    SideEffect {
        source.app = app
        source.enabled = enabled && app != null
        source.corner = corner
        source.ring = ring
        source.artwork = { app?.let { loader.cached(it, sizePx) } }
    }
    // Resolve off the main thread while the icon is on screen, so a tap never waits for it.
    val context = LocalContext.current
    val night = LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK
    LaunchedEffect(source, app?.key, app?.iconVersion, night) {
        source.splash = app?.let { SplashColors.resolve(context.applicationContext, it, night) }
    }
    DisposableEffect(host, source) {
        host.sources.add(source)
        onDispose { host.sources.remove(source) }
    }
    // The card stands in for this icon while it opens, waits and lands (reference hides it too).
    return host.request?.source === source
}

internal enum class GridMotion { None, Out, In }

/** A home-page grid: its window bounds and the outermost occupied icon ring. */
internal class LaunchGridScene(val bounds: WindowBounds) {
    var maxRing: Int = 0
}

/**
 * Purpose: move one home-grid icon with the sibling clock, scaled about the grid anchor.
 * Invocation: IconGrid for single-cell entries on home pages only (not folders or previews).
 * Contract: draw-phase transform only; no layout change, bitmap or extra View. [pivot] is the
 * anchor (grid center column, reference center row) in this cell's own size fractions.
 * Visual: icons burst outward behind the growing card, then fly back in ring by ring.
 */
@Composable
internal fun LaunchGridCell(
    host: AppLaunchTransitions,
    scene: LaunchGridScene,
    ring: Int,
    pivot: TransformOrigin,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            if (host.activeScene !== scene) return@graphicsLayer
            val scale = host.cellScale(ring)
            scaleX = scale
            scaleY = scale
            alpha = host.cellAlpha(ring)
            transformOrigin = pivot
        },
        contentAlignment = Alignment.TopCenter,
    ) { CompositionLocalProvider(LocalLaunchRing provides ring) { content() } }
}

/**
 * Average colour of the icon's opaque edge, sampled at 16 points on a ring just inside its
 * rounded shape (the cached icon is masked, so its corners are transparent). Used as the app
 * card's starting colour so the card first reads as the icon. Null when nothing opaque is found
 * or the bitmap cannot be read; the caller then uses the splash colour.
 */
private fun iconEdgeColor(image: ImageBitmap): Color? = runCatching {
    val bitmap = image.asAndroidBitmap()
    val w = bitmap.width
    val h = bitmap.height
    var r = 0
    var g = 0
    var b = 0
    var n = 0
    for (i in 0 until EDGE_SAMPLES) {
        val angle = i * 2.0 * Math.PI / EDGE_SAMPLES
        val x = (w / 2.0 + Math.cos(angle) * w * EDGE_RADIUS).toInt().coerceIn(0, w - 1)
        val y = (h / 2.0 + Math.sin(angle) * h * EDGE_RADIUS).toInt().coerceIn(0, h - 1)
        val p = bitmap.getPixel(x, y)
        if (android.graphics.Color.alpha(p) < 250) continue
        r += android.graphics.Color.red(p)
        g += android.graphics.Color.green(p)
        b += android.graphics.Color.blue(p)
        n++
    }
    if (n == 0) null else Color(r / n, g / n, b / n)
}.getOrNull()

private const val EDGE_SAMPLES = 16
/** Ring radius as a fraction of the icon size: inside the masked corners, outside most logos. */
private const val EDGE_RADIUS = 0.42
