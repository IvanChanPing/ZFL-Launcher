package com.zfl.launcher.ui.home

import org.junit.Assert.*
import org.junit.Test

class AppLaunchSequenceTest {
    @Test fun newerTapReplacesPendingLaunchAndOldCallbacksCannotDispatch() {
        val sequence = AppLaunchSequence()
        val first = sequence.begin()
        val second = sequence.begin()
        assertFalse(sequence.dispatch(first))
        sequence.finish(first)
        assertEquals(AppLaunchPhase.Opening, sequence.stage.phase)
        assertTrue(sequence.dispatch(second))
        assertFalse(sequence.dispatch(second))
    }

    @Test fun returnRequiresDispatchAndActualDeparture() {
        val sequence = AppLaunchSequence()
        sequence.resume()
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
        val token = sequence.begin()
        sequence.resume()
        assertEquals(AppLaunchPhase.Opening, sequence.stage.phase)
        sequence.dispatch(token)
        sequence.resume()
        assertEquals(AppLaunchPhase.Dispatched, sequence.stage.phase)
        sequence.pause()
        sequence.pause() // onStop after onPause is idempotent.
        assertEquals(AppLaunchPhase.Away, sequence.stage.phase)
        sequence.resume()
        assertEquals(AppLaunchPhase.Returning, sequence.stage.phase)
        sequence.finish(token)
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
    }

    @Test fun interruptionNeverDispatchesAnUnissuedTap() {
        val sequence = AppLaunchSequence()
        val token = sequence.begin()
        sequence.pause()
        sequence.resume()
        assertFalse(sequence.dispatch(token))
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
    }

    @Test fun failedLaunchCannotArmReturn() {
        val sequence = AppLaunchSequence()
        val token = sequence.begin()
        assertTrue(sequence.dispatch(token))
        sequence.finish(token)
        sequence.pause()
        sequence.resume()
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
    }

    @Test fun resetInvalidatesOpeningAndReturningWork() {
        val sequence = AppLaunchSequence()
        val token = sequence.begin()
        sequence.dispatch(token)
        sequence.pause()
        sequence.resume()
        sequence.reset()
        val next = sequence.begin()
        sequence.finish(token)
        assertTrue(sequence.dispatch(next))
    }

    @Test fun pauseDuringReturnDoesNotReplayItLater() {
        val sequence = AppLaunchSequence()
        val token = sequence.begin()
        sequence.dispatch(token)
        sequence.pause()
        sequence.resume()
        sequence.pause()
        sequence.resume()
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
    }

    @Test fun firstReadyObservationNeverIncludesTimeSpentUnready() {
        val readiness = AppEntryReadiness(0, 48, 0, 420)
        assertEquals(AppEntryDecision.Wait, readiness.observe(0, false, 100f, 200f))
        assertEquals(AppEntryDecision.Wait, readiness.observe(200, true, 100f, 200f))
        assertEquals(AppEntryDecision.Wait, readiness.observe(247, true, 100f, 200f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(248, true, 100f, 200f))
    }

    @Test fun losingReadinessRestartsTheClockEvenWithIdenticalDimensions() {
        val readiness = AppEntryReadiness(0, 48, 0, 420)
        readiness.observe(0, true, 100f, 200f)
        readiness.observe(40, false, 100f, 200f)
        assertEquals(AppEntryDecision.Wait, readiness.observe(100, true, 100f, 200f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(148, true, 100f, 200f))
    }

    @Test fun resizeRestartsReadinessAndMissingTargetsHaveBoundedOptionalWait() {
        val readiness = AppEntryReadiness(0, 48, 0, 420)
        readiness.observe(0, true, 100f, 200f)
        assertEquals(AppEntryDecision.Wait, readiness.observe(48, true, 200f, 100f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(96, true, 200f, 100f))
        val missing = AppEntryReadiness(0, 48, 0, 420)
        assertEquals(AppEntryDecision.Wait, missing.observe(419, false, 100f, 200f))
        assertEquals(AppEntryDecision.Skip, missing.observe(420, false, 100f, 200f))
    }

    @Test fun returnWaitsForTheReferenceMinimumDelay() {
        val readiness = AppEntryReadiness(0, 10, 35, 1500)
        readiness.observe(0, true, 100f, 200f)
        assertEquals(AppEntryDecision.Wait, readiness.observe(20, true, 100f, 200f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(35, true, 100f, 200f))
    }

    @Test fun motionMatchesTheTunedReferenceTiming() {
        // 4x6 grid: center row 2, rings grow outward from the two middle columns.
        assertEquals(2, LaunchMotion.centerRow(4, 6))
        assertEquals(0, LaunchMotion.ring(1, 2, 4, 6))
        assertEquals(0, LaunchMotion.ring(2, 2, 4, 6))
        assertEquals(4, LaunchMotion.ring(0, 5, 4, 6))
        assertEquals(1015, LaunchMotion.sceneDuration(4)) // 45 + 1470 - 500
        assertEquals(650, LaunchMotion.sceneDuration(0))
        assertEquals(1f, LaunchMotion.remaining(2, 0f), 0f)
        assertEquals(0f, LaunchMotion.remaining(2, 1115f), 0f) // 45 + 1070
        assertEquals(1f, LaunchMotion.stripRemaining(299f, 1015), 0f)
        assertEquals(0.5f, LaunchMotion.AccelerateDecelerate.transform(0.5f), 1e-6f)
        // The card starts full, lands exactly when the grid ends, and never moves backwards.
        for (ring in 0..6) {
            val end = LaunchMotion.sceneDuration(ring)
            assertEquals(1f, LaunchMotion.synchronizedReturnRemaining(ring, 0f), 0f)
            assertEquals(0f, LaunchMotion.synchronizedReturnRemaining(ring, end.toFloat()), 0f)
            var last = 1f
            for (t in 0..end step 5) {
                val r = LaunchMotion.synchronizedReturnRemaining(ring, t.toFloat())
                assertTrue(r <= last + 1e-6f)
                last = r
            }
        }
        // A grid icon's card lands with its own ring: never later than the grid, earlier for inner rings.
        for (maxRing in 0..6) for (ring in 0..maxRing) {
            // The outer ring keeps the grid card (sparse scenes have a 650 ms floor); inner rings end with their ring.
            val end = if (ring >= maxRing) LaunchMotion.sceneDuration(maxRing)
                else minOf(LaunchMotion.sceneDuration(maxRing), kotlin.math.ceil((LaunchMotion.delay(ring) + LaunchMotion.duration(ring)) * LaunchMotion.CARD_CLOSE_STRETCH).toInt())
            assertEquals(1f, LaunchMotion.cardReturnRemaining(ring, maxRing, 0f), 0f)
            assertEquals(0f, LaunchMotion.cardReturnRemaining(ring, maxRing, end.toFloat()), 0f)
            assertTrue(end <= LaunchMotion.sceneDuration(maxRing))
            var last = 1f
            for (t in 0..end step 5) {
                val r = LaunchMotion.cardReturnRemaining(ring, maxRing, t.toFloat())
                assertTrue(r <= last + 1e-6f)
                last = r
            }
        }
        assertEquals(350f, LaunchMotion.delay(0).toFloat() + LaunchMotion.duration(0), 0f)
        assertEquals(0f, LaunchMotion.cardReturnRemaining(0, 3, 350f * LaunchMotion.CARD_CLOSE_STRETCH), 0f)
        assertTrue(LaunchMotion.cardReturnRemaining(0, 3, 350f) > 0f)
        // Dock (no ring) keeps the outer-ring card.
        assertEquals(LaunchMotion.synchronizedReturnRemaining(3, 200f), LaunchMotion.cardReturnRemaining(null, 3, 200f), 0f)
    }

    @Test fun cardTurnsFromIconToColourPastHalfway() {
        assertEquals(0f, LaunchMotion.cardColorFade(0f, 0.5f, 0.85f), 0f)
        assertEquals(0f, LaunchMotion.cardColorFade(0.5f, 0.5f, 0.85f), 0f)
        assertEquals(0.5f, LaunchMotion.cardColorFade(0.675f, 0.5f, 0.85f), 1e-5f)
        assertEquals(1f, LaunchMotion.cardColorFade(0.85f, 0.5f, 0.85f), 0f)
        assertEquals(1f, LaunchMotion.cardColorFade(1f, 0.5f, 0.85f), 0f)
        var last = 0f
        for (i in 0..100) {
            val f = LaunchMotion.cardColorFade(i / 100f, 0.5f, 0.85f)
            assertTrue(f >= last)
            last = f
        }
    }

    @Test fun cardCornerStartsAsIconAndFlattensAsCardStretches() {
        // Square card (the pressed icon): the icon's own corner.
        assertEquals(0.22f, LaunchMotion.cardCornerRatio(100f, 100f, 0.22f), 1e-5f)
        // Full portrait screen: square corners.
        assertEquals(0f, LaunchMotion.cardCornerRatio(1080f, 2400f, 0.22f), 0f)
        // The card corner never exceeds the enlarged icon's corner arc minus the cropped overhang.
        val w = 100f; val h = 120f
        val r = LaunchMotion.cardCornerRatio(w, h, 0.22f) * w
        assertEquals(h * 0.22f - (h - w) / 2f, r, 1e-3f)
    }

    @Test fun cardCornerIsNeverSharp() {
        // Starts at the icon's corner, ends at the screen corner, never below the minimum.
        assertEquals(30f, LaunchMotion.cardCornerPx(0f, 30f, 120f, 0f), 1e-4f)
        assertEquals(75f, LaunchMotion.cardCornerPx(0.5f, 30f, 120f, 0f), 1e-4f)
        assertEquals(120f, LaunchMotion.cardCornerPx(1f, 30f, 120f, 0f), 1e-4f)
        assertEquals(60f, LaunchMotion.cardCornerPx(0.1f, 30f, 120f, 60f), 1e-4f)
        for (i in 0..100) assertTrue(LaunchMotion.cardCornerPx(i / 100f, 30f, 120f, 0f) >= 30f)
    }
}
