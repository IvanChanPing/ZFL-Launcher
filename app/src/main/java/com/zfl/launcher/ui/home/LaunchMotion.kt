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
 * card has no clock of its own: it lands with the first (centre) ring of icons.
 * All times are milliseconds and scale with the system animator duration setting.
 * Verification: AppLaunchSequenceTest covers the pure functions; pixels need a device.
 * Visual: center icons settle first, outer rings later, dock last.
 */
internal object LaunchMotion {
    const val PRESS_SCALE = 0.84f
    /** Half of ValueAnimator's 300 ms default, per stage (press, then grow). */
    const val CARD_STAGE_MS = 150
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
    /** The card lands with the first (centre) ring of icons. */
    val CARD_CLOSE_MS = DELAYS[0] + DURATIONS[0]
    /** Same curve shape as the icons' fly-in, ((1 - t)^8). */
    const val CARD_CLOSE_POWER = 8f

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
     * Card return progress (1 = full screen, 0 = on its icon) at [elapsed] ms of the grid return.
     * Every card lands when the first (centre) ring of icons lands: the centre ring's curve over
     * [closeMs] (default = that ring's landing time), whichever icon was tapped. Capped at the
     * scene end. [closeMs] and [power] can be tuned live on preview builds (LiveTuning).
     */
    fun cardReturnRemaining(maxRing: Int, elapsed: Float, closeMs: Int = CARD_CLOSE_MS, power: Float = CARD_CLOSE_POWER): Float {
        val end = minOf(sceneDuration(maxRing), closeMs).toFloat()
        if (elapsed <= 0f) return 1f
        if (elapsed >= end) return 0f
        return Math.pow(1.0 - elapsed / end, power.toDouble()).toFloat()
    }

    fun stripRemaining(elapsed: Float, sceneDuration: Int): Float {
        val inverse = 1f - clamp((elapsed - STRIP_START_MS) / maxOf(1f, (sceneDuration - STRIP_START_MS).toFloat()))
        val square = inverse * inverse
        return square * square * square * square
    }
}
