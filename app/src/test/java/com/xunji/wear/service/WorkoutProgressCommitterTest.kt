package com.xunji.wear.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WorkoutProgressCommitterTest {
    @Test
    fun repeatedTapsAreRejectedAndFinishAndRestSeeCommittedProgress() = runTest {
        val busy = mutableListOf<Boolean>()
        val gate = CompletableDeferred<Unit>()
        val writes = mutableListOf<String>()
        val committer = WorkoutProgressCommitter(this, busy::add)
        assertTrue(committer.submit { gate.await(); writes += "skip" })
        assertEquals(listOf(true), busy)
        assertFalse(committer.submit { writes += "complete" })
        assertFalse(committer.submit { writes += "skip again" })
        val rest = async { committer.withLock { writes += "rest" } }
        val finish = async { committer.withLock { writes += "finish"; writes.toList() } }
        runCurrent()
        assertFalse(finish.isCompleted)
        gate.complete(Unit)
        rest.await()
        assertEquals(listOf("skip", "rest", "finish"), finish.await())
        assertEquals(listOf(true, false, true, false, true, false), busy)
        assertTrue(committer.submit { writes += "next session" })
    }

    @Test
    fun scopeCancellationCannotSplitPersistenceFromPublicationOrLeaveBusyLocked() = runTest {
        val busy = mutableListOf<Boolean>()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val gate = CompletableDeferred<Unit>()
        var published = false
        val committer = WorkoutProgressCommitter(scope, busy::add)
        assertTrue(committer.submit { gate.await(); published = true })
        runCurrent()
        scope.cancel()
        gate.complete(Unit)
        runCurrent()
        assertTrue(published)
        assertEquals(listOf(true, false), busy)
        committer.withLock { assertTrue(published) }
    }

    @Test
    fun failedPersistenceClearsBusyAndAllowsRetry() = runTest {
        val errors = mutableListOf<Throwable>()
        val busy = mutableListOf<Boolean>()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val committer = WorkoutProgressCommitter(scope, busy::add) { error ->
            if (error != null) errors += error
        }
        var fail = true
        var retried = false
        assertTrue(committer.submit {
            if (fail) error("write failed")
            retried = true
        })
        runCurrent()
        assertEquals("write failed", errors.single().message)
        assertEquals(listOf(true, false), busy)
        assertFalse(committer.submit { error("must not discard pending progress") })
        fail = false
        assertTrue(committer.retry())
        runCurrent()
        assertTrue(retried)
        scope.cancel()
    }
}
