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
        val readiness = AppEntryReadiness(0, 48, 420)
        assertEquals(AppEntryDecision.Wait, readiness.observe(0, false, 100f, 200f))
        assertEquals(AppEntryDecision.Wait, readiness.observe(200, true, 100f, 200f))
        assertEquals(AppEntryDecision.Wait, readiness.observe(247, true, 100f, 200f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(248, true, 100f, 200f))
    }

    @Test fun losingReadinessRestartsTheClockEvenWithIdenticalDimensions() {
        val readiness = AppEntryReadiness(0, 48, 420)
        readiness.observe(0, true, 100f, 200f)
        readiness.observe(40, false, 100f, 200f)
        assertEquals(AppEntryDecision.Wait, readiness.observe(100, true, 100f, 200f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(148, true, 100f, 200f))
    }

    @Test fun resizeRestartsReadinessAndMissingTargetsHaveBoundedOptionalWait() {
        val readiness = AppEntryReadiness(0, 48, 420)
        readiness.observe(0, true, 100f, 200f)
        assertEquals(AppEntryDecision.Wait, readiness.observe(48, true, 200f, 100f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(96, true, 200f, 100f))
        val missing = AppEntryReadiness(0, 48, 420)
        assertEquals(AppEntryDecision.Wait, missing.observe(419, false, 100f, 200f))
        assertEquals(AppEntryDecision.Skip, missing.observe(420, false, 100f, 200f))
    }
}
