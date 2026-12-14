package com.xunji.wear.service

import com.xunji.wear.core.security.UserPreferences
import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.data.model.WorkoutSetItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WorkoutOptimisticProgressTest {
    private val prefs = UserPreferences(defaultRestSeconds = 60)
    private fun initial(sets: Int = 2) = ActiveWorkoutState(session = WorkoutSession(
        sessionId = "session", planId = "plan", sourceType = PlanSourceType.TODAY_TRAIN,
        title = "训练", dateStr = "2026-12-11", startTimeMillis = 0,
        movements = listOf(WorkoutMovementItem("动作", sets = List(sets) { WorkoutSetItem(it) })),
        clientRequestId = "request"
    ))

    @Test
    fun restIsPublishedBeforeBlockedWriteAndPublicationDoesNotResetPauseOrAdjustments() = runTest {
        val state = MutableStateFlow(initial())
        val gate = CompletableDeferred<Unit>()
        val committer = WorkoutProgressCommitter(this, { busy -> state.update { it.copy(isUpdating = busy) } })
        val committed = initial().afterCompletingSet(prefs, 1_000).session
        assertTrue(committer.submit(optimistic = {
            state.update { it.afterCompletingSet(prefs, 1_000) }
        }) {
            gate.await()
            state.update { it.copy(session = committed) }
        })
        assertTrue(state.value.restTimer.isRunning)
        assertTrue(state.value.isUpdating)
        assertEquals(1, state.value.currentSetIndex)
        assertEquals(61_000L, state.value.restTimer.endElapsedRealtimeMs)
        assertFalse(committer.submit { fail("duplicate tap") })
        assertFalse(committer.submit { state.update { requireNotNull(it.afterSkippingCurrentMovement()) } })
        state.update { it.copy(isPaused = true, restTimer = it.restTimer.adjustedBy(15, 11_000)) }
        val paused = state.value.restTimer
        gate.complete(Unit)
        runCurrent()
        assertEquals(paused, state.value.restTimer)
        assertTrue(state.value.isPaused)
        assertFalse(state.value.isUpdating)
        assertEquals(76_000L, state.value.restTimer.endElapsedRealtimeMs)
    }

    @Test
    fun skipRestAndFinishWaitForSetWriteWithoutReopeningRest() = runTest {
        val state = MutableStateFlow(initial())
        val gate = CompletableDeferred<Unit>()
        val writes = mutableListOf<String>()
        val committer = WorkoutProgressCommitter(this, {})
        committer.submit(optimistic = { state.update { it.afterCompletingSet(prefs, 1_000) } }) {
            gate.await()
            writes += "set"
        }
        val timer = state.value.restTimer
        assertNotNull(state.claimRestCompletion(timer, allowPaused = true))
        val actualRest = timer.actualRestAt(13_000)
        val rest = async { committer.enqueue { writes += "rest:$actualRest" } }
        val finish = async { committer.withLock { writes += "finish" } }
        runCurrent()
        assertFalse(finish.isCompleted)
        assertFalse(state.value.restTimer.isRunning)
        gate.complete(Unit)
        rest.await()
        finish.await()
        assertEquals(listOf("set", "rest:12", "finish"), writes)
        assertFalse(state.value.restTimer.isRunning)
    }

    @Test
    fun failedSetAndRestStayQueuedAndFinishCannotReportSuccessUntilRetried() = runTest {
        val errors = mutableListOf<Throwable?>()
        val committer = WorkoutProgressCommitter(this, {}, errors::add)
        var failSet = true
        var failRest = true
        val writes = mutableListOf<String>()
        committer.submit {
            if (failSet) error("set failed")
            writes += "set"
        }
        committer.enqueue {
            if (failRest) error("rest failed")
            writes += "rest"
        }
        assertEquals("set failed", errors.last()?.message)
        var finished = false
        try {
            committer.withLock { finished = true }
            fail("finish must fail when progress cannot be saved")
        } catch (expected: IllegalStateException) {
            assertEquals("set failed", expected.message)
        }
        assertFalse(finished)
        failSet = false
        assertTrue(committer.retry())
        runCurrent()
        assertEquals(listOf("set"), writes)
        assertEquals("rest failed", errors.last()?.message)
        failRest = false
        assertTrue(committer.retry())
        runCurrent()
        committer.withLock { finished = true }
        assertTrue(finished)
        assertEquals(listOf("set", "rest"), writes)
        assertNull(errors.last())
    }

    @Test
    fun finalSetPublishesCompletionImmediatelyButFinishWaitsForPersistence() = runTest {
        var state = initial(1)
        val gate = CompletableDeferred<Unit>()
        var persisted = false
        val committer = WorkoutProgressCommitter(this, {})
        committer.submit(optimistic = { state = state.afterCompletingSet(prefs, 5_000) }) {
            gate.await()
            persisted = true
        }
        assertTrue(state.allSetsCompleted)
        assertTrue(state.hasReachedEnd)
        assertFalse(state.restTimer.isRunning)
        assertFalse(persisted)
        val finish = async { committer.withLock { assertTrue(persisted) } }
        runCurrent()
        assertFalse(finish.isCompleted)
        gate.complete(Unit)
        finish.await()
    }

    @Test
    fun completingLastAvailableSetAfterSkippingEarlierSetsPromptsEndWithoutClaimingAllDone() {
        val before = initial().copy(currentSetIndex = 1)
        val after = before.afterCompletingSet(prefs, 5_000)
        assertTrue(after.hasReachedEnd)
        assertFalse(after.allSetsCompleted)
        assertFalse(after.restTimer.isRunning)
        assertFalse(requireNotNull(after.session).movements[0].sets[0].done)
        assertTrue(requireNotNull(after.session).movements[0].sets[1].done)
    }
}
