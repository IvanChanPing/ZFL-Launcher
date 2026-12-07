package com.zfl.launcher.ui.home

import androidx.compose.animation.core.Easing
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/**
 * Purpose: the tuned timing of the app open/return motion, kept as plain numbers.
 * Invocation: AppLaunchOverlay (card), AppLaunchTransitions (grid clock), IconGrid and the dock.
 * Contract: the card presses to 0.84 then grows (150 + 150 ms, AccelerateDecelerate); sibling
 * icons fly outward over 450 ms and back in by ring; the dock rises after 300 ms. On return the
 * card has no clock of its own: it follows its icon's ring and lands with it (dock: outer ring).
 * All times are milliseconds and scale with the system animator duration setting.
 * Verification: AppLaunchSequenceTest covers the pure functions; pixels need a device.
 * Visual: center icons settle first, outer rings later, dock last.
 */
internal object LaunchMotion {
    const val PRESS_SCALE = 0.84f
    /** Per open stage (press, then grow); 225 ms each (was 150) for a slower open. */
    const val CARD_STAGE_MS = 225
    /** A grid icon's card return runs its own ring's curve stretched by this (slower close). */
    const val CARD_CLOSE_STRETCH = 1.5f
    const val OPEN_MS = 450
    const val STRIP_START_MS = 300
    const val RETURN_DELAY_MS = 35L
    /** Geometry must stay ready across two observations at least this far apart. */
    const val SETTLE_MS = 48L
    /** Longest wait for a return target; only skips the optional motion. */
    const val VISUAL_WAIT_MS = 1500L
    /** A dispatched launch that never pauses Home releases the full card after this long. */
    const val DEPART_WAIT_MS = 3000L

    private val DELAYS = intArrayOf(0, 30, 45, 45, 45, 45, 45)
    private val DURATIONS = intArrayOf(350, 750, 1070, 1310, 1470, 1550, 1550)

    /** Android's AccelerateDecelerateInterpolator as a Compose easing. */
    val AccelerateDecelerate = Easing { x -> (cos((x + 1) * PI) / 2.0 + 0.5).toFloat() }

    fun clamp(x: Float): Float = x.coerceIn(0f, 1f)
    fun delay(ring: Int): Int = DELAYS[ring.coerceIn(0, 6)]
    fun duration(ring: Int): Int = DURATIONS[ring.coerceIn(0, 6)]

    fun centerRow(columns: Int, rows: Int): Int {
        if (columns == 4 && rows in 4..6) return if (rows == 6) 2 else 1
        if (columns == 5 && rows == 4) return 1
        return maxOf(0, (rows - 1) / 2)
    }

    fun ring(column: Int, row: Int, columns: Int, rows: Int): Int {
        val left = maxOf(0, (columns - 1) / 2)
        val right = maxOf(left, columns / 2)
        val horizontal = minOf(abs(column - left), abs(column - right))
        return minOf(6, horizontal + abs(row - centerRow(columns, rows)))
    }

    fun sceneDuration(maxRing: Int): Int {
        val reference = delay(maxRing) + duration(maxRing) - 500
        return if (reference > STRIP_START_MS) reference else 650
    }

    fun remaining(ring: Int, elapsed: Float): Float {
        val inverse = 1f - clamp((elapsed - delay(ring)) / duration(ring))
        val square = inverse * inverse
        return square * square * square * square
    }

    /**
     * Card return progress (1 = full screen, 0 = on its icon) at [elapsed] ms of the grid return.
     * Uses the outer ring's curve; the scene ends before that ring's tail, so the tail is removed
     * and the range renormalized. A sparse scene's 650 ms floor stretches only the card's sampling.
     */
    fun synchronizedReturnRemaining(maxRing: Int, elapsed: Float): Float {
        val end = sceneDuration(maxRing)
        if (elapsed <= 0f) return 1f
        if (elapsed >= end) return 0f
        val span = minOf(end, delay(maxRing) + duration(maxRing)).toFloat()
        val tail = remaining(maxRing, span)
        return clamp((remaining(maxRing, elapsed * span / end) - tail) / (1f - tail))
    }

    /**
     * Card return progress for an icon in grid ring [sourceRing] (null = dock), on the same grid
     * clock as the siblings. A grid icon's card uses exactly its own ring's curve, so it lands
     * together with the icons around it instead of waiting for the outermost ring; the end is
     * capped at the scene end like every ring. The dock keeps the outer-ring card (dock rises last).
     */
    fun cardReturnRemaining(sourceRing: Int?, maxRing: Int, elapsed: Float): Float {
        if (sourceRing == null || sourceRing >= maxRing) return synchronizedReturnRemaining(maxRing, elapsed)
        val end = minOf(sceneDuration(maxRing).toFloat(), (delay(sourceRing) + duration(sourceRing)) * CARD_CLOSE_STRETCH)
        if (elapsed <= 0f) return 1f
        if (elapsed >= end) return 0f
        val tail = remaining(sourceRing, end / CARD_CLOSE_STRETCH)
        return clamp((remaining(sourceRing, elapsed / CARD_CLOSE_STRETCH) - tail) / (1f - tail))
    }

    /**
     * App card colour change: 0 = the icon, 1 = the splash colour, rising linearly between growth
     * [start] and [end] (growth 0 = on the icon, 1 = full screen; close runs it backwards).
     */
    fun cardColorFade(growth: Float, start: Float, end: Float): Float =
        if (end <= start) (if (growth >= end) 1f else 0f) else clamp((growth - start) / (end - start))

    /**
     * Corner ratio (of the card's short side) while the enlarged icon covers a [width] x [height]
     * card. The icon is a square of the long side, cropped on the other axis, so its own corner
     * ([iconRatio] of its side) only reaches the card corner minus the cropped overhang. Keeping the
     * card corner inside that arc means the icon's transparent corners never show; it reaches 0 as
     * soon as the overhang covers the corner, so the corners flatten early in the growth.
     */
    fun cardCornerRatio(width: Float, height: Float, iconRatio: Float): Float {
        val short = minOf(width, height)
        val long = maxOf(width, height)
        if (short <= 0f) return 0f
        val radius = long * iconRatio.coerceIn(0f, 0.5f) - (long - short) / 2f
        return (radius / short).coerceIn(0f, 0.5f)
    }

    /**
     * App card corner radius in px: eases from the icon's corner [startPx] to the phone screen's
     * corner [endPx] with growth (0 = on the icon, 1 = full screen), never sharper than
     * [minimumPx] (the enlarged icon's own corner, so its masked corners never show Home).
     */
    fun cardCornerPx(growth: Float, startPx: Float, endPx: Float, minimumPx: Float): Float =
        maxOf(minimumPx, startPx + (endPx - startPx) * clamp(growth))

    fun stripRemaining(elapsed: Float, sceneDuration: Int): Float {
        val inverse = 1f - clamp((elapsed - STRIP_START_MS) / maxOf(1f, (sceneDuration - STRIP_START_MS).toFloat()))
        val square = inverse * inverse
        return square * square * square * square
    }
}
