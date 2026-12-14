package com.xunji.wear.service

import com.xunji.wear.data.local.WorkoutSessionEntity
import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutPlan
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.data.repository.PreparedWorkoutSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutStartCommitterTest {
    private val plan = WorkoutPlan("plan", PlanSourceType.TODAY_TRAIN, "训练", "2026-12-10")

    @Test
    fun cancellationDuringPreparationDoesNotPersistOrActivate() = runTest {
        var writes = 0
        var activations = 0
        val starter = WorkoutStartCommitter(
            prepare = { awaitCancellation() },
            persist = { writes++; it.session },
            activate = { activations++ }
        )
        val job = launch { starter.start(plan) }
        runCurrent()
        job.cancel()
        job.join()
        assertEquals(0, writes)
        assertEquals(0, activations)
    }

    @Test
    fun cancellationAtEndOfPreparationDoesNotCrossCommitBoundary() = runTest {
        var writes = 0
        var activations = 0
        val starter = WorkoutStartCommitter(
            prepare = {
                currentCoroutineContext().cancel()
                prepared(it, "session")
            },
            persist = { writes++; it.session },
            activate = { activations++ }
        )
        val job = launch { starter.start(plan) }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(0, writes)
        assertEquals(0, activations)
    }

    @Test
    fun cancellationAfterCommitBeginsStillActivatesPersistedSession() = runTest {
        val releaseInsert = CompletableDeferred<Unit>()
        val prepared = prepared(plan, "session")
        var stored: WorkoutSession? = null
        var published: WorkoutSession? = null
        val starter = WorkoutStartCommitter(
            prepare = { prepared },
            persist = {
                stored = it.session
                releaseInsert.await()
                it.session
            },
            activate = { published = it }
        )
        val job = launch { starter.start(plan) }
        runCurrent()
        assertEquals(prepared.session, stored)
        job.cancel()
        releaseInsert.complete(Unit)
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(stored, published)
        assertEquals(stored, starter.start(plan))
    }

    @Test
    fun deniedHealthPermissionsStillPublishPersistedSessionWithoutStartingService() = runTest {
        var stored: WorkoutSession? = null
        var published: WorkoutSession? = null
        var serviceAttempts = 0
        val starter = WorkoutStartCommitter(
            prepare = { prepared(it, "session") },
            persist = { stored = it.session; it.session },
            activate = {
                tryStartHealthForegroundService(false, false) { serviceAttempts++ }
                published = it
            }
        )
        val started = starter.start(plan)
        assertEquals(started, stored)
        assertEquals(started, published)
        assertEquals(0, serviceAttempts)
        assertEquals(started, starter.start(plan))
    }

    @Test
    fun serviceFailureIsReportedWithoutPublishingAndRetryReusesIdentity() = runTest {
        var writes = 0
        var preparations = 0
        var serviceFails = true
        var published: WorkoutSession? = null
        val attempts = mutableListOf<WorkoutSession>()
        val starter = WorkoutStartCommitter(
            prepare = { preparations++; prepared(it, "session") },
            persist = { writes++; it.session },
            activate = {
                attempts += it
                if (serviceFails) throw IllegalStateException("service rejected")
                published = it
            }
        )
        val failure = runCatching { starter.start(plan) }.exceptionOrNull()
        assertEquals("service rejected", failure?.message)
        assertNull(published)
        serviceFails = false
        val started = starter.start(plan)
        assertEquals(1, writes)
        assertEquals(1, preparations)
        assertEquals(listOf(started, started), attempts)
        assertEquals(attempts[0].clientRequestId, started.clientRequestId)
        assertEquals(started, published)
    }

    @Test
    fun concurrentSamePlanRequestsShareOneCommitAndActivation() = runTest {
        val releaseInsert = CompletableDeferred<Unit>()
        var writes = 0
        var activations = 0
        val starter = WorkoutStartCommitter(
            prepare = { prepared(it, "session") },
            persist = { writes++; releaseInsert.await(); it.session },
            activate = { activations++ }
        )
        val first = async { starter.start(plan) }
        runCurrent()
        val second = async { starter.start(plan) }
        runCurrent()
        releaseInsert.complete(Unit)
        assertEquals(first.await(), second.await())
        assertEquals(1, writes)
        assertEquals(1, activations)
    }

    @Test
    fun switchingPlansRemainsAllowedAndFailedSwitchKeepsPreviousPublishedState() = runTest {
        val otherPlan = plan.copy(id = "other")
        val stored = mutableListOf<WorkoutSession>()
        var published: WorkoutSession? = null
        var serviceFails = false
        val starter = WorkoutStartCommitter(
            prepare = { prepared(it, it.id) },
            persist = { stored += it.session; it.session },
            activate = {
                if (serviceFails) throw IllegalStateException("service rejected")
                published = it
            }
        )
        val original = starter.start(plan)
        serviceFails = true
        assertTrue(runCatching { starter.start(otherPlan) }.isFailure)
        assertEquals(original, published)
        serviceFails = false
        val switched = starter.start(otherPlan)
        assertEquals(listOf(original, switched), stored)
        assertEquals(switched, published)
        assertNull(original.endTimeMillis)
        assertEquals(prepared(plan, plan.id).session, original)
    }

    @Test
    fun persistenceFailureDoesNotActivateAndAllowsRetry() = runTest {
        var failInsert = true
        var activations = 0
        val starter = WorkoutStartCommitter(
            prepare = { prepared(it, "session") },
            persist = {
                if (failInsert) throw IllegalStateException("database unavailable")
                it.session
            },
            activate = { activations++ }
        )
        assertTrue(runCatching { starter.start(plan) }.isFailure)
        assertEquals(0, activations)
        failInsert = false
        starter.start(plan)
        assertEquals(1, activations)
    }

    @Test
    fun finishingAllowsNewSessionForSamePlan() = runTest {
        var preparations = 0
        val starter = WorkoutStartCommitter(
            prepare = { prepared(it, "session-${++preparations}") },
            persist = { it.session },
            activate = {}
        )
        assertEquals("session-1", starter.start(plan).sessionId)
        starter.clear()
        assertEquals("session-2", starter.start(plan).sessionId)
    }

    private fun prepared(plan: WorkoutPlan, id: String): PreparedWorkoutSession {
        val session = WorkoutSession(
            sessionId = id,
            planId = plan.id,
            sourceType = plan.sourceType,
            title = plan.title,
            dateStr = plan.dateStr,
            startTimeMillis = 1000L,
            movements = plan.movements,
            clientRequestId = "request-$id"
        )
        return PreparedWorkoutSession(
            session,
            WorkoutSessionEntity(
                session.sessionId, session.planId, session.sourceType.name, session.title,
                session.dateStr, session.remoteLocalId, session.startTimeMillis, null,
                "[]", "{}", session.syncStatus.name, session.syncMessage, session.clientRequestId
            )
        )
    }
}
