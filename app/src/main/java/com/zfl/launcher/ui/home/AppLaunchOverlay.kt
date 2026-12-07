package com.zfl.launcher.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.zfl.launcher.settings.LocalSettingsState
import com.zfl.launcher.ui.shape.iconOutline
import com.zfl.launcher.ui.theme.Motion
import com.zfl.launcher.ui.theme.Tokens
import kotlin.math.roundToInt

/**
 * Purpose: draw a launcher-owned launch/return card inside the existing Compose root.
 * Invocation: HomeScreen's last child, above HomeOverlays and outside HomeBlur's capture layer.
 * Contract: only one cached icon is retained; no software snapshots, per-icon Views, draw veto or
 * private OS gesture protocol. Frame-clock tween respects system animation scale. Completion is
 * generation-checked. Return waits transparently for settled geometry; the original resume effect
 * stays active even if the target is gone. Disposal/cancellation never dispatches an old tap.
 * Verification: syntax and host lifecycle/readiness tests; Android/UI/performance pending.
 * Visual: ZFL menu-colored card with the user's icon corners expands from the tapped icon; on
 * return it contracts toward current icon geometry. This is not a preview of the external app.
 */
@Composable
internal fun AppLaunchOverlay() {
    val host = LocalAppLaunchTransitions.current ?: return
    val stage = host.stage
    val request = host.request
    val settings = LocalSettingsState.current
    val returning = stage.phase == AppLaunchPhase.Returning
    val progress = remember(stage.generation, returning) { Animatable(if (returning) 1f else 0f) }
    var returnReady by remember(stage.generation, returning) { mutableStateOf(false) }
    LaunchedEffect(stage, settings.openCloseAnimation, settings.resumeAnimation) {
        if (request == null) return@LaunchedEffect
        if (!settings.openCloseAnimation || (returning && !settings.resumeAnimation)) {
            // Turning motion off still dispatches a tap that has already been accepted.
            if (stage.phase == AppLaunchPhase.Opening) host.dispatch(stage.generation)
            else host.finish(stage.generation)
            return@LaunchedEffect
        }
        when (stage.phase) {
            AppLaunchPhase.Opening -> {
                progress.animateTo(1f, tween(Motion.PUSH_MS, easing = Motion.IosEasing))
                withFrameNanos { } // Present the final launcher card before handing off.
                host.dispatch(stage.generation)
            }
            AppLaunchPhase.Returning -> {
                val began = withFrameNanos { it / 1_000_000 }
                val readiness = AppEntryReadiness(began, Tokens.AppLaunchSettleMs, Motion.PUSH_MS.toLong())
                var decision = AppEntryDecision.Wait
                while (decision == AppEntryDecision.Wait) {
                    val now = withFrameNanos { it / 1_000_000 }
                    val root = host.rootBounds.current()
                    decision = readiness.observe(now, host.returnBounds() != null, root.width, root.height)
                }
                if (decision == AppEntryDecision.Ready) {
                    returnReady = true
                    progress.animateTo(0f, tween(Motion.PUSH_MS, easing = Motion.IosEasing))
                }
                host.finish(stage.generation)
            }
            else -> Unit
        }
    }
    Canvas(Modifier.fillMaxSize().then(host.rootBounds.modifier).graphicsLayer()) {
        // After platform dispatch, remove the card even if the app has not paused Home yet.
        // Only the return marker remains; delayed or translucent activities cannot cover Home.
        if (request == null || (stage.phase != AppLaunchPhase.Opening && !returning) ||
            (returning && !returnReady)) return@Canvas
        val root = host.rootBounds.current()
        val target = if (returning) host.returnBounds() ?: return@Canvas else request.bounds
        val local = target.translate(-root.topLeft)
        val p = progress.value.coerceIn(0f, 1f)
        val card = lerp(local, Rect(0f, 0f, size.width, size.height), p)
        val path = iconOutline(card.width, card.height, request.source.corner * (1f - p))
        translate(card.left, card.top) {
            clipPath(path) {
                drawRect(Tokens.MenuBackground)
                val width = local.width.roundToInt().coerceAtLeast(1)
                val height = local.height.roundToInt().coerceAtLeast(1)
                drawImage(
                    request.image,
                    dstOffset = IntOffset(((card.width - width) / 2).roundToInt(), ((card.height - height) / 2).roundToInt()),
                    dstSize = IntSize(width, height),
                    alpha = 1f - p,
                )
            }
        }
    }
}
