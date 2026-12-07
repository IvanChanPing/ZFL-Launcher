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
        // Every card lands when the first (centre) ring lands: 350 ms, the same for every page size.
        assertEquals(350, LaunchMotion.CARD_CLOSE_MS)
        for (maxRing in 0..6) {
            assertEquals(1f, LaunchMotion.cardReturnRemaining(maxRing, 0f), 0f)
            assertEquals(0f, LaunchMotion.cardReturnRemaining(maxRing, 350f), 0f)
            var last = 1f
            for (t in 0..350 step 5) {
                val r = LaunchMotion.cardReturnRemaining(maxRing, t.toFloat())
                assertTrue(r <= last + 1e-6f)
                last = r
            }
            // Same curve as the centre ring's icons.
            assertEquals(LaunchMotion.remaining(0, 120f), LaunchMotion.cardReturnRemaining(maxRing, 120f), 1e-5f)
        }
        // Live-tuned values: a shorter close ends sooner; a longer one never outlasts the grid.
        assertEquals(0f, LaunchMotion.cardReturnRemaining(3, 200f, closeMs = 200), 0f)
        assertEquals(0f, LaunchMotion.cardReturnRemaining(3, LaunchMotion.sceneDuration(3).toFloat(), closeMs = 3000), 0f)
    }
}
