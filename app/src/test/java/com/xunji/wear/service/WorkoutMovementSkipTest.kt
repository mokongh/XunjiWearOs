package com.xunji.wear.service

import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.SuperSetSubItem
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.data.model.WorkoutSetItem
import com.xunji.wear.data.remote.XunjiPayloadMapper
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class WorkoutMovementSkipTest {
    private val done = WorkoutSetItem(0, weight = "20", reps = "8", done = true, actualRestSeconds = 45)
    private val undone = WorkoutSetItem(1, weight = "20", reps = "8")
    private val session = WorkoutSession(
        sessionId = "session", planId = "plan", sourceType = PlanSourceType.TODAY_TRAIN,
        title = "训练", dateStr = "2026-12-10", startTimeMillis = 1000L,
        movements = listOf(
            WorkoutMovementItem("当前动作", sets = listOf(done, undone, undone.copy(setIndex = 2))),
            WorkoutMovementItem("下一动作", sets = listOf(done, undone))
        ),
        clientRequestId = "request"
    )

    @Test
    fun skipPreservesAllRecordsAndSelectsFirstUndoneSetInLaterMovement() {
        val next = requireNotNull(ActiveWorkoutState(session = session).afterSkippingCurrentMovement())
        assertSame(session, next.session)
        assertEquals(2, requireNotNull(next.session).completedSets)
        assertEquals(1, next.currentMovementIndex)
        assertEquals(1, next.currentSetIndex)
        assertFalse(next.allSetsCompleted)
        assertFalse(next.hasReachedEnd)
        assertNull(next.session?.endTimeMillis)
    }

    @Test
    fun skippingLastMovementRequestsEndWithoutWrappingCompletingOrFinishingSession() {
        val timer = RestTimerState(isRunning = true, totalSeconds = 60, remainingSeconds = 30)
        val state = ActiveWorkoutState(session = session, currentMovementIndex = 1, restTimer = timer, isPaused = true)
        val next = requireNotNull(state.afterSkippingCurrentMovement())
        assertEquals(1, next.currentMovementIndex)
        assertTrue(next.hasReachedEnd)
        assertFalse(next.allSetsCompleted)
        assertEquals(RestTimerState(), next.restTimer)
        assertTrue(next.isPaused)
        assertSame(session, next.session)
        assertEquals(3, session.totalSets - session.completedSets)
        assertNull(next.session?.endTimeMillis)
        val canceled = next.copy(hasReachedEnd = false, currentMovementIndex = 0, currentSetIndex = 1)
        assertFalse(canceled.hasReachedEnd)
        assertFalse(requireNotNull(canceled.currentSet).done)
    }

    @Test
    fun completingFinalSetNeverReturnsToEarlierSkippedMovement() {
        val updated = session.copy(movements = listOf(
            session.movements[0], session.movements[1].copy(sets = listOf(done, undone.copy(done = true)))
        ))
        assertNull(findNextUndoneIndices(updated, 1, 1))
        assertEquals(2, updated.totalSets - updated.completedSets)
        assertEquals(0 to 2, findNextUndoneIndices(session, 0, 1))
        assertEquals(1 to 1, findNextUndoneIndices(session, 0, 2))
    }

    @Test
    fun selectionBypassesEmptyAndCompletedLaterMovementsAndStopsAtEnd() {
        val source = session.copy(movements = listOf(
            session.movements[0], WorkoutMovementItem("空动作"),
            WorkoutMovementItem("完成动作", sets = listOf(done)), session.movements[1]
        ))
        val next = requireNotNull(ActiveWorkoutState(session = source).afterSkippingCurrentMovement())
        assertEquals(3, next.currentMovementIndex)
        assertTrue(requireNotNull(next.afterSkippingCurrentMovement()).hasReachedEnd)
        val onlyEmpty = session.copy(movements = listOf(WorkoutMovementItem("空动作")))
        val emptyEnd = requireNotNull(ActiveWorkoutState(session = onlyEmpty).afterSkippingCurrentMovement())
        assertTrue(emptyEnd.hasReachedEnd)
        assertFalse(emptyEnd.allSetsCompleted)
        assertEquals(0, onlyEmpty.totalSets)
    }

    @Test
    fun missingEndedAndInvalidSelectionsDoNotChange() {
        assertNull(ActiveWorkoutState().afterSkippingCurrentMovement())
        assertNull(ActiveWorkoutState(session = session.copy(movements = emptyList())).afterSkippingCurrentMovement())
        for (index in listOf(-1, 2, Int.MAX_VALUE)) {
            assertNull(ActiveWorkoutState(session = session, currentMovementIndex = index).afterSkippingCurrentMovement())
        }
        assertNull(ActiveWorkoutState(session = session.copy(endTimeMillis = 2000)).afterSkippingCurrentMovement())
    }

    @Test
    fun skipAndSerializationPreserveOriginalDoneMetricsAndActualRestForOfficialSync() {
        val next = requireNotNull(ActiveWorkoutState(session = session).afterSkippingCurrentMovement())
        val restored = Json.decodeFromString<WorkoutSession>(Json.encodeToString(requireNotNull(next.session)))
        assertEquals(session, restored)
        val payload = XunjiPayloadMapper.buildUpsertTrainRequest(restored)
        val sets = payload["res"]!!.jsonArray[0].jsonObject["movements"]!!.jsonArray[0]
            .jsonObject["sets"]!!.jsonArray
        assertEquals(3, sets.size)
        assertTrue(sets[0].jsonObject["done"]!!.jsonPrimitive.boolean)
        assertFalse(sets[1].jsonObject["done"]!!.jsonPrimitive.boolean)
        assertFalse(sets[2].jsonObject["done"]!!.jsonPrimitive.boolean)
        assertEquals("20", sets[1].jsonObject["weight"]!!.jsonPrimitive.content)
        assertEquals("8", sets[1].jsonObject["reps"]!!.jsonPrimitive.content)
        assertEquals("45", sets[0].jsonObject["restSeconds"]!!.jsonPrimitive.content)
        assertNull(sets[1].jsonObject["restSeconds"])
        assertNull(sets[1].jsonObject["skipped"])
    }

    @Test
    fun skippingOnlySupersetRequestsEndButDoesNotCompleteRoundOrChildren() {
        val round = WorkoutSetItem(0, superSetItems = listOf(
            SuperSetSubItem("杠铃卧推", weight = "40", reps = "10"),
            SuperSetSubItem("引体向上", reps = "8", selfWeight = true)
        ))
        val source = session.copy(movements = listOf(
            WorkoutMovementItem("超级组", isSuperSet = true, sets = listOf(round))
        ))
        val state = requireNotNull(ActiveWorkoutState(session = source).afterSkippingCurrentMovement())
        assertTrue(state.hasReachedEnd)
        assertFalse(state.allSetsCompleted)
        assertSame(source, state.session)
        val set = XunjiPayloadMapper.buildUpsertTrainRequest(source)["res"]!!.jsonArray[0]
            .jsonObject["movements"]!!.jsonArray[0].jsonObject["sets"]!!.jsonArray[0].jsonObject
        assertFalse(set["done"]!!.jsonPrimitive.boolean)
        val children = set["items"]!!.jsonArray.map { it.jsonObject["set"]!!.jsonObject }
        assertTrue(children.none { it["done"]!!.jsonPrimitive.boolean })
        assertEquals("40", children[0]["weight"]!!.jsonPrimitive.content)
        assertEquals("8", children[1]["reps"]!!.jsonPrimitive.content)
        assertNull(set["restSeconds"])
    }
}
