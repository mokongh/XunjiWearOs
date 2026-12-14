package com.xunji.wear.service

import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class RestTimerTest {
    private val session = WorkoutSession(
        sessionId = "session", planId = "plan", sourceType = PlanSourceType.TODAY_TRAIN,
        title = "workout", dateStr = "2026-12-11", startTimeMillis = 1_000L,
        movements = emptyList(), clientRequestId = "request"
    )
    private val timer = RestTimerState(
        isRunning = true,
        totalSeconds = 60,
        remainingSeconds = 60,
        startedElapsedRealtimeMs = 1_000L,
        endElapsedRealtimeMs = 61_000L
    )

    @Test
    fun signedAdjustmentsUseClockRatherThanStaleDisplay() {
        val shortened = timer.adjustedBy(-15, 21_100L)
        assertEquals(25, shortened.remainingSeconds)
        assertEquals(45, shortened.totalSeconds)
        assertEquals(46_000L, shortened.endElapsedRealtimeMs)
        assertEquals(timer.copy(remainingSeconds = 40), shortened.adjustedBy(15, 21_100L))
    }

    @Test
    fun shorteningFifteenOrLessClampsAtNowAndPreservesActualRestForPersistence() {
        for (remaining in listOf(0L, 1L, 1_000L, 14_999L, 15_000L)) {
            val now = timer.endElapsedRealtimeMs - remaining
            val shortened = timer.adjustedBy(-15, now)
            assertEquals(0, shortened.remainingSeconds)
            assertEquals(now, shortened.endElapsedRealtimeMs)
            assertEquals(((now - 1_000L) / 1000L).toInt(), shortened.actualRestAt(now))
        }
    }

    @Test
    fun pausedAdjustmentAndSkipExcludeCurrentPause() {
        val pauseStarted = 51_000L
        val shortened = timer.adjustedBy(-15, pauseStarted)
        assertEquals(0, shortened.remainingSeconds)
        assertEquals(50, shortened.actualRestAt(pauseStarted))
        assertEquals(50, timer.actualRestAt(pauseStarted))
    }

    @Test
    fun resumeShiftsBothClocksAndKeepsAdjustedRemainingAndActualRest() {
        val shortened = timer.adjustedBy(-15, 21_000L)
        val resumed = shortened.copy(
            startedElapsedRealtimeMs = shortened.startedElapsedRealtimeMs + 100_000L,
            endElapsedRealtimeMs = shortened.endElapsedRealtimeMs + 100_000L
        )
        assertEquals(25, resumed.remainingAt(121_000L))
        assertEquals(45, resumed.actualRestAt(146_000L))
    }

    @Test
    fun extremesCannotOverflowOrProduceNegativeDisplayOrPersistence() {
        assertEquals(0, timer.adjustedBy(Int.MIN_VALUE, 1_000L).remainingSeconds)
        val extended = timer.adjustedBy(Int.MAX_VALUE, 1_000L)
        assertEquals(Int.MAX_VALUE, extended.totalSeconds)
        assertEquals(Int.MAX_VALUE, extended.remainingSeconds)
        assertEquals(1, timer.actualRestAt(1_000L))
        assertEquals(0, timer.remainingAt(99_000L))
        assertEquals(RestTimerState(), RestTimerState().adjustedBy(-15, 1_000L))
    }

    @Test
    fun halfSecondPollingEmitsOneTickPerFinalSecondAndNoneAtExpiry() {
        val haptics = RestCountdownHaptics()
        val ticks = mutableListOf<Int>()
        for (now in 55_000L..61_000L step 500L) {
            val remaining = timer.remainingAt(now)
            if (haptics.shouldTick(timer, remaining)) ticks += remaining
        }
        assertEquals(listOf(5, 4, 3, 2, 1), ticks)
    }

    @Test
    fun nextTickTargetsCountdownBoundariesInsteadOfAccumulatingPollingDrift() {
        assertEquals(1_000L, timer.nextTickDelayAt(55_000L))
        assertEquals(850L, timer.nextTickDelayAt(55_150L))
        assertEquals(1L, timer.nextTickDelayAt(55_999L))
        assertEquals(1_000L, timer.nextTickDelayAt(61_000L))
        assertEquals(1_000L, RestTimerState().nextTickDelayAt(55_000L))
        var now = 55_150L
        val haptics = RestCountdownHaptics()
        val ticks = mutableListOf<Int>()
        while (now < 61_000L) {
            if (haptics.shouldTick(timer, timer.remainingAt(now))) ticks += timer.remainingAt(now)
            now += timer.nextTickDelayAt(now) + 40L
        }
        assertEquals(listOf(5, 4, 3, 2, 1), ticks)
    }

    @Test
    fun shortRestsEmitEveryRemainingSecondWithSchedulingJitter() {
        for (duration in listOf(3, 5)) {
            val short = timer.copy(
                totalSeconds = duration,
                remainingSeconds = duration,
                endElapsedRealtimeMs = 1_000L + duration * 1_000L
            )
            val haptics = RestCountdownHaptics()
            val ticks = mutableListOf<Int>()
            var now = 1_020L
            while (now <= short.endElapsedRealtimeMs) {
                val snapshot = ActiveWorkoutState(session = session, restTimer = short)
                val remaining = short.remainingAt(now)
                val latest = snapshot.afterRestTick(snapshot, 0L, remaining)
                if (latest.canPlayRestTick(snapshot, remaining, now) &&
                    haptics.shouldTick(short, remaining)
                ) ticks += remaining
                now += short.nextTickDelayAt(now) + 30L
            }
            assertEquals((duration downTo 1).toList(), ticks)
        }
    }

    @Test
    fun sleepingPastSecondsDoesNotReplayStaleHapticsInABurst() {
        val haptics = RestCountdownHaptics()
        assertTrue(haptics.shouldTick(timer, timer.remainingAt(56_000L)))
        assertTrue(haptics.shouldTick(timer, timer.remainingAt(60_000L)))
        assertFalse(haptics.shouldTick(timer, timer.remainingAt(61_000L)))
    }

    @Test
    fun extensionsRearmCountdownAndNewRestDoesNotInheritDeduplication() {
        val haptics = RestCountdownHaptics()
        assertTrue(haptics.shouldTick(timer, 5))
        assertFalse(haptics.shouldTick(timer, 5))
        assertFalse(haptics.shouldTick(timer, 20))
        assertTrue(haptics.shouldTick(timer, 5))
        assertTrue(haptics.shouldTick(timer.copy(completedSetIndex = 1), 5))
        haptics.reset()
        assertTrue(haptics.shouldTick(timer, 5))
    }

    @Test
    fun pauseResumeDoesNotRepeatTheSameSecond() {
        val haptics = RestCountdownHaptics()
        assertTrue(haptics.shouldTick(timer, 5))
        val resumed = timer.copy(
            startedElapsedRealtimeMs = 101_000L,
            endElapsedRealtimeMs = 161_000L
        )
        assertFalse(haptics.shouldTick(resumed, 5))
        assertTrue(haptics.shouldTick(resumed, 4))
    }

    @Test
    fun staleTickerCannotOverwritePauseAdjustmentOrNewSession() {
        val snapshot = ActiveWorkoutState(session = session, restTimer = timer)
        val paused = snapshot.copy(isPaused = true, restTimer = timer.copy(remainingSeconds = 5))
        val adjusted = snapshot.copy(restTimer = timer.adjustedBy(15, 56_000L))
        val replaced = snapshot.copy(session = session.copy(sessionId = "next"))
        for (latest in listOf(paused, adjusted, replaced)) {
            assertSame(latest, latest.afterRestTick(snapshot, 55L, 5))
        }
        assertEquals(5, snapshot.afterRestTick(snapshot, 55L, 5).restTimer.remainingSeconds)
    }

    @Test
    fun completionAtomicallyClaimsOnlyMatchingTimerAndHonorsPause() {
        val original = ActiveWorkoutState(session = session, restTimer = timer)
        val state = MutableStateFlow(original)
        val adjusted = timer.adjustedBy(15, 56_000L)
        state.value = original.copy(restTimer = adjusted)
        assertNull(state.claimRestCompletion(timer, allowPaused = false))
        assertEquals(adjusted, state.value.restTimer)
        state.value = original.copy(isPaused = true)
        assertNull(state.claimRestCompletion(timer, allowPaused = false))
        assertEquals(timer, state.value.restTimer)
        assertEquals(state.value, state.claimRestCompletion(timer, allowPaused = true))
        assertEquals(RestTimerState(), state.value.restTimer)
        assertTrue(state.value.isPaused)
        assertNull(state.claimRestCompletion(timer, allowPaused = true))
    }

    @Test
    fun preferenceSuspensionDoesNotConsumeSuppressedTick() = runTest {
        val snapshot = ActiveWorkoutState(session = session, restTimer = timer)
        val state = MutableStateFlow(snapshot.afterRestTick(snapshot, 55L, 5))
        val haptics = RestCountdownHaptics()
        val preferenceRead = CompletableDeferred<Unit>()
        val preferenceReady = CompletableDeferred<Unit>()
        var ticks = 0
        val pending = launch {
            preferenceRead.complete(Unit)
            preferenceReady.await()
            if (state.value.canPlayRestTick(snapshot, 5, 56_000L) &&
                haptics.shouldTick(timer, 5)
            ) ticks++
        }
        preferenceRead.await()
        state.value = state.value.copy(isPaused = true)
        preferenceReady.complete(Unit)
        pending.join()
        assertEquals(0, ticks)
        state.value = state.value.copy(isPaused = false)
        assertTrue(state.value.canPlayRestTick(snapshot, 5, 56_000L))
        assertTrue(haptics.shouldTick(timer, 5))
        assertFalse(haptics.shouldTick(timer, 5))
        assertFalse(state.value.canPlayRestTick(snapshot, 5, 57_000L))
        state.value = state.value.copy(restTimer = timer.adjustedBy(15, 56_000L))
        assertFalse(state.value.canPlayRestTick(snapshot, 5, 56_000L))
    }
}
