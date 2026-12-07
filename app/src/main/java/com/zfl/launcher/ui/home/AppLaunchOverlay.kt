package com.zfl.launcher.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntSize
import com.zfl.launcher.settings.LocalSettingsState
import com.zfl.launcher.ui.shape.iconOutline
import com.zfl.launcher.ui.theme.Tokens
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Purpose: the white "app card" open/return animation (Settings → open/close animation).
 * Invocation: HomeScreen's last child, above HomeOverlays. Started by MainActivity.launchFromIcon.
 * Sequence:
 *  1. Tap: the tapped icon hides; the card (starting as the icon itself) presses to 0.84
 *     (150 ms), then grows to fill the screen (150 ms), both AccelerateDecelerate. The card's
 *     colour changes from the icon's own edge colour to the app's splash colour as it grows, and
 *     the icon stays drawn on top the whole time. Sibling icons fly outward.
 *  2. Full card: the app is launched with a clip-reveal from the full-screen card and the icon
 *     splash style, so the app's splash appears over the card. The card STAYS full while Home is
 *     paused/stopped (removing it at dispatch flashed Home before the app drew).
 *  3. Return: the card stays full until Home is resumed, focused and laid out (35 ms minimum,
 *     48 ms stable), then shrinks into the icon while siblings fly back in by ring, on ONE
 *     clock: the card follows its own icon's ring curve and lands with that ring (dock icons:
 *     the outer ring's curve, landing on the grid's final frame).
 * Contract: generation-checked; a new tap, pause before dispatch, rotation or disposal never
 * dispatches an old tap. If Home is not paused within 3 s of dispatch the card is released.
 * Verification: host sequence/readiness tests; Android build + on-device look still required.
 * Visual: appCard — a card that starts as the tapped icon and grows to full screen while its
 * colour shifts from the icon's colour to the app's splash colour (white if unknown); the icon
 * stays on top at its own shape (capped at Tokens.AppCardIconMax); corners ease from the icon's
 * rounding to square and back on close. Closing is the exact reverse.
 */
@Composable
internal fun AppLaunchOverlay() {
    val host = LocalAppLaunchTransitions.current ?: return
    val stage = host.stage
    val request = host.request
    val settings = LocalSettingsState.current
    // Card geometry: scale = lerp(press, full screen, growth); position follows growth.
    val press = remember(stage.generation) { Animatable(1f) }
    val growth = remember(stage.generation) { Animatable(if (stage.phase == AppLaunchPhase.Opening) 0f else 1f) }
    var target by remember(stage.generation) { mutableStateOf<Rect?>(null) }
    // Return progress written by the shared grid clock (1 = full screen, 0 = on the icon).
    var returnRemaining by remember(stage.generation) { mutableFloatStateOf(1f) }
    LaunchedEffect(stage, settings.openCloseAnimation, settings.resumeAnimation) {
        if (request == null) return@LaunchedEffect
        when (stage.phase) {
            AppLaunchPhase.Opening -> {
                // Turning motion off still dispatches a tap that has already been accepted.
                if (!settings.openCloseAnimation) {
                    host.dispatch(stage.generation)
                    return@LaunchedEffect
                }
                coroutineScope {
                    val siblings = launch { host.runGrid(outward = true) }
                    press.animateTo(LaunchMotion.PRESS_SCALE, tween(LaunchMotion.CARD_STAGE_MS, easing = LaunchMotion.AccelerateDecelerate))
                    growth.animateTo(1f, tween(LaunchMotion.CARD_STAGE_MS, easing = LaunchMotion.AccelerateDecelerate))
                    withFrameNanos { } // Present the full card before the app is started over it.
                    host.dispatch(stage.generation)
                    siblings.cancel()
                }
            }
            AppLaunchPhase.Dispatched -> {
                // Home normally pauses within a few hundred ms. A launch that never takes over
                // must not leave a white screen on top of Home.
                delay(LaunchMotion.DEPART_WAIT_MS)
                host.finish(stage.generation)
            }
            AppLaunchPhase.Returning -> {
                if (!settings.resumeAnimation) {
                    host.finish(stage.generation)
                    return@LaunchedEffect
                }
                val began = withFrameNanos { it / 1_000_000 }
                val readiness = AppEntryReadiness(began, LaunchMotion.SETTLE_MS, LaunchMotion.RETURN_DELAY_MS, LaunchMotion.VISUAL_WAIT_MS)
                var decision = AppEntryDecision.Wait
                while (decision == AppEntryDecision.Wait) {
                    val now = withFrameNanos { it / 1_000_000 }
                    val root = host.rootBounds.current()
                    decision = readiness.observe(now, host.focused && root.width > 0f, root.width, root.height)
                }
                val landing = if (decision == AppEntryDecision.Ready) host.returnBounds() else null
                if (landing != null) {
                    target = landing
                    press.snapTo(1f)
                    host.markReturnPlayed()
                    val ring = request.source.ring
                    host.runGrid(outward = false) { elapsed, maxRing ->
                        returnRemaining = LaunchMotion.cardReturnRemaining(ring, maxRing, elapsed)
                    }
                }
                host.finish(stage.generation)
            }
            else -> Unit
        }
    }
    Canvas(Modifier.fillMaxSize().then(host.rootBounds.modifier).graphicsLayer()) {
        // Drawn through Opening, Dispatched, Away and Returning: Home never shows between the
        // full card and the app, and the card is still full when Home comes back.
        val pending = request ?: return@Canvas
        if (stage.phase == AppLaunchPhase.Idle) return@Canvas
        val root = host.rootBounds.current()
        val icon = (target ?: pending.bounds).translate(-root.topLeft)
        if (icon.width <= 0f || icon.height <= 0f) return@Canvas
        val fullX = size.width / icon.width
        val fullY = size.height / icon.height
        val g = (if (target != null) returnRemaining else growth.value).coerceIn(0f, 1f)
        val scaleX = press.value + (fullX - press.value) * g
        val scaleY = press.value + (fullY - press.value) * g
        val width = icon.width * scaleX
        val height = icon.height * scaleY
        val centerX = icon.center.x + (size.width / 2f - icon.center.x) * g
        val centerY = icon.center.y + (size.height / 2f - icon.center.y) * g
        // Card colour shifts from the icon's own edge colour (so at the start the card reads as the
        // icon) to the app's splash colour as it grows; close runs the same path backwards.
        val fill = lerp(pending.iconColor, pending.color, LaunchMotion.cardColorFade(g, Tokens.AppCardFadeStart, Tokens.AppCardFadeEnd))
        // Corners ease from the icon's rounding to square while growing (and back while landing).
        val outline = iconOutline(width, height, LaunchMotion.cardCornerRatio(g, pending.source.corner, Tokens.AppCardCornerPower))
        // The icon never fades: one uniform scale (the smaller axis, never stretched), centred on
        // the card and capped at the platform splash icon size (Tokens.AppCardIconMax).
        val uniform = minOf(scaleX, scaleY, Tokens.AppCardIconMax.toPx() / icon.width)
        val artW = icon.width * uniform
        val artH = icon.height * uniform
        val artOutline = iconOutline(artW, artH, pending.source.corner)
        translate(centerX - width / 2f, centerY - height / 2f) {
            clipPath(outline) {
                drawRect(fill, size = Size(width, height))
                translate((width - artW) / 2f, (height - artH) / 2f) {
                    clipPath(artOutline) {
                        drawImage(
                            pending.image,
                            dstSize = IntSize(artW.roundToInt().coerceAtLeast(1), artH.roundToInt().coerceAtLeast(1)),
                        )
                    }
                }
            }
        }
    }
}
