package com.xunji.wear.service

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import com.xunji.wear.core.feedback.RestAlertFeedback
import com.xunji.wear.core.security.ApiKeyStore
import com.xunji.wear.core.security.UserPreferences
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutPlan
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.data.model.WorkoutSetItem
import com.xunji.wear.data.repository.PreparedWorkoutSession
import com.xunji.wear.data.repository.XunjiRepository
import com.xunji.wear.widget.XunjiWorkoutWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class RestTimerState(
    val isRunning: Boolean = false,
    val totalSeconds: Int = 0,
    val remainingSeconds: Int = 0,
    val completedMovementIndex: Int = 0,
    val completedSetIndex: Int = 0,
    val startedElapsedRealtimeMs: Long = 0L,
    val endElapsedRealtimeMs: Long = 0L
) {
    internal fun remainingAt(elapsedMs: Long): Int =
        ((endElapsedRealtimeMs - elapsedMs).coerceAtLeast(0L).plus(999L) / 1000L)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    internal fun adjustedBy(seconds: Int, elapsedMs: Long): RestTimerState {
        if (!isRunning) return this
        val end = (endElapsedRealtimeMs + seconds * 1000L).coerceAtLeast(elapsedMs)
        return copy(
            totalSeconds = (totalSeconds.toLong() + seconds).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            endElapsedRealtimeMs = end,
            remainingSeconds = ((end - elapsedMs + 999L) / 1000L)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        )
    }

    internal fun actualRestAt(elapsedMs: Long): Int =
        ((elapsedMs - startedElapsedRealtimeMs).coerceAtLeast(0L) / 1000L)
            .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()

    internal fun nextTickDelayAt(elapsedMs: Long): Long {
        val remainingMs = endElapsedRealtimeMs - elapsedMs
        return if (!isRunning || remainingMs <= 0L) 1_000L
        else ((remainingMs - 1L) % 1_000L) + 1L
    }

    val progress: Float
        get() = if (totalSeconds <= 0) 0f
        else (remainingSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
}

data class ActiveWorkoutState(
    val session: WorkoutSession? = null,
    val currentMovementIndex: Int = 0,
    val currentSetIndex: Int = 0,
    val elapsedWorkoutSeconds: Long = 0L,
    val restTimer: RestTimerState = RestTimerState(),
    val healthMetrics: LiveHealthMetrics = LiveHealthMetrics(),
    val allSetsCompleted: Boolean = false,
    val isPaused: Boolean = false,
    val isUpdating: Boolean = false,
    val progressError: String? = null,
    val hasReachedEnd: Boolean = false
) {
    val currentMovement: WorkoutMovementItem?
        get() = session?.movements?.getOrNull(currentMovementIndex)

    val currentSet: WorkoutSetItem?
        get() = currentMovement?.sets?.getOrNull(currentSetIndex)
}

/**
 * 只承载「结构」信息的 UI 侧状态：换动作、换组、暂停、进出休息、全部完成时才会变。
 * 秒数与心率各有独立 Flow，因此 1Hz 的计时不会让整页/整个 Pager 重组。
 */
data class WorkoutStructure(
    val session: WorkoutSession? = null,
    val currentMovementIndex: Int = 0,
    val currentSetIndex: Int = 0,
    val isPaused: Boolean = false,
    val allSetsCompleted: Boolean = false,
    val isResting: Boolean = false,
    val completedSets: Int = 0,
    val totalSets: Int = 0,
    val isUpdating: Boolean = false,
    val progressError: String? = null,
    val hasReachedEnd: Boolean = false,
    val unfinishedSets: Int = 0
) {
    val currentMovement: WorkoutMovementItem?
        get() = session?.movements?.getOrNull(currentMovementIndex)

    val currentSet: WorkoutSetItem?
        get() = currentMovement?.sets?.getOrNull(currentSetIndex)
}

/**
 * Single source of truth for an active workout session across ForegroundService and Wear Compose UI.
 * Uses SystemClock.elapsedRealtime() for drift-free countdowns across Ambient / Doze transitions.
 */
class WorkoutSessionController(
    private val context: Context,
    private val repository: XunjiRepository,
    private val apiKeyStore: ApiKeyStore,
    private val healthMetricsManager: HealthMetricsManager,
    private val feedback: RestAlertFeedback,
    private val scope: CoroutineScope
) {

    private val _state = MutableStateFlow(ActiveWorkoutState())
    val state: StateFlow<ActiveWorkoutState> = _state.asStateFlow()

    /**
     * 结构变化流（低频）：只订阅它的界面不会被每秒的秒数推动重组。
     */
    val structure: Flow<WorkoutStructure> = _state
        .map { it.toStructure() }
        .distinctUntilChanged()

    fun currentStructure(): WorkoutStructure = _state.value.toStructure()

    /** 训练已用秒数（约 1Hz），只在计时文本节点订阅。 */
    val elapsedSeconds: Flow<Long> = _state
        .map { it.elapsedWorkoutSeconds }
        .distinctUntilChanged()

    /** 休息倒计时状态（约 1Hz），只在休息页订阅。 */
    val restTimerState: Flow<RestTimerState> = _state
        .map { it.restTimer }
        .distinctUntilChanged()

    /** 实时心率（约 1Hz），只在心率节点订阅。 */
    val heartRate: Flow<Int?> = _state
        .map { it.healthMetrics.currentHeartRateBpm }
        .distinctUntilChanged()

    /** Ambient（息屏常亮）用：分钟粒度，避免 AOD 每秒刷新。 */
    val elapsedMinutes: Flow<Long> = _state
        .map { it.elapsedWorkoutSeconds / 60L }
        .distinctUntilChanged()

    /** Ambient 用：剩余休息分钟数（向上取整）。 */
    val restRemainingMinutes: Flow<Int> = _state
        .map { ((it.restTimer.remainingSeconds + 59) / 60).coerceAtLeast(0) }
        .distinctUntilChanged()

    private var tickerJob: Job? = null
    private val vibrationEnabled = apiKeyStore.vibrationEnabledFlow
        .stateIn(scope, SharingStarted.Eagerly, true)
    private val restWakeLock: PowerManager.WakeLock? by lazy {
        runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "xunji:rest_timer")?.apply {
                setReferenceCounted(false)
            }
        }.getOrNull()
    }
    private val wakeLockGuard = Any()
    private var healthCollectorJob: Job? = null
    private val preferences = apiKeyStore.preferencesFlow
        .stateIn(scope, SharingStarted.Eagerly, null)
    private val progress = WorkoutProgressCommitter(
        scope,
        onUpdating = { updating -> _state.update { it.copy(isUpdating = updating) } },
        onError = { error -> _state.update { it.copy(progressError = error?.message ?: error?.javaClass?.simpleName) } }
    )

    // Pause bookkeeping: total wall-clock time spent paused, and the start of the current pause.
    private var totalPausedMs: Long = 0L
    private var pauseStartedWallMs: Long = 0L
    private var pauseStartedElapsedMs: Long = 0L

    private val workoutStart = WorkoutStartCommitter(
        prepare = { plan ->
            withContext(Dispatchers.IO) { repository.prepareSessionFromPlan(plan) }
        },
        persist = { prepared ->
            withContext(Dispatchers.IO) { repository.startPreparedSession(prepared) }
        },
        activate = { session ->
            // 健康权限缺失或系统禁止服务时仍发布训练状态，不承诺后台保活。
            WorkoutForegroundService.start(context, session.title)
            val (firstMoveIdx, firstSetIdx) = findFirstUndoneIndices(session)
            totalPausedMs = 0L
            _state.value = ActiveWorkoutState(
                session = session,
                currentMovementIndex = firstMoveIdx,
                currentSetIndex = firstSetIdx,
                elapsedWorkoutSeconds = 0L,
                allSetsCompleted = session.totalSets > 0 && session.completedSets >= session.totalSets
            )
            startHealthTracking()
            startTicker()
            scope.launch { XunjiWorkoutWidget.triggerUpdateAllSafely(context) }
        }
    )

    suspend fun startWorkout(plan: WorkoutPlan): WorkoutSession {
        preferences.first { it != null }
        return workoutStart.start(plan)
    }

    fun selectMovement(movementIndex: Int) {
        if (_state.value.isUpdating) return
        val session = _state.value.session ?: return
        val movement = session.movements.getOrNull(movementIndex) ?: return
        val nextSetIndex = movement.sets.indexOfFirst { !it.done }.takeIf { it >= 0 } ?: 0
        _state.update {
            it.copy(
                currentMovementIndex = movementIndex,
                currentSetIndex = nextSetIndex,
                hasReachedEnd = false
            )
        }
    }

    fun dismissEndPrompt() {
        _state.update { it.copy(hasReachedEnd = false) }
    }

    /** 跳过只推进流程，不修改组记录；到达末尾后由 UI 询问是否结束。 */
    fun skipCurrentMovement(): Boolean {
        val snapshot = _state.value
        val session = snapshot.session ?: return false
        if (session.movements.getOrNull(snapshot.currentMovementIndex) == null) return false
        return progress.submit {
            _state.update { current ->
                if (current.session?.sessionId != session.sessionId) current
                else current.afterSkippingCurrentMovement() ?: current
            }
            syncRestWakeLock()
        }
    }

    /**
     * 先进入休息，再在同一提交边界内落库；失败保留待写记录，不回退已流逝的休息。
     */
    fun completeCurrentSet() {
        val snapshot = _state.value
        val session = snapshot.session ?: return
        val moveIdx = snapshot.currentMovementIndex
        val setIdx = snapshot.currentSetIndex
        val set = session.movements.getOrNull(moveIdx)?.sets?.getOrNull(setIdx) ?: return
        if (set.done) return

        val prefs = preferences.value ?: return
        val accepted = progress.submit(
            optimistic = {
                val now = if (_state.value.isPaused) pauseStartedElapsedMs else SystemClock.elapsedRealtime()
                _state.update { it.afterCompletingSet(prefs, now) }
                syncRestWakeLock()
            }
        ) {
            val updated = checkNotNull(repository.markSetCompleted(session.sessionId, moveIdx, setIdx)) {
                "训练进度保存失败：训练不存在或已结束"
            }
            _state.update { it.copy(session = updated) }
        }
        if (accepted) feedback.playSetCompletedHaptic(prefs.enableVibration)
    }

    fun retryProgressSave(): Boolean = progress.retry()

    /** Pauses the workout clock, the rest countdown and Health Services tracking. */
    fun pauseWorkout() {
        if (_state.value.isPaused || _state.value.session == null) return
        pauseStartedWallMs = System.currentTimeMillis()
        pauseStartedElapsedMs = SystemClock.elapsedRealtime()
        _state.update {
            it.copy(
                isPaused = true,
                restTimer = if (it.restTimer.isRunning) {
                    it.restTimer.copy(remainingSeconds = it.restTimer.remainingAt(pauseStartedElapsedMs))
                } else it.restTimer
            )
        }
        syncRestWakeLock()
        scope.launch { healthMetricsManager.pauseTracking() }
    }

    /** Resumes a paused workout; the rest countdown continues from where it stopped. */
    fun resumeWorkout() {
        if (!_state.value.isPaused) return
        val pausedWall = (System.currentTimeMillis() - pauseStartedWallMs).coerceAtLeast(0L)
        val pausedElapsed = (SystemClock.elapsedRealtime() - pauseStartedElapsedMs).coerceAtLeast(0L)
        totalPausedMs += pausedWall
        _state.update { current ->
            val timer = current.restTimer
            current.copy(
                isPaused = false,
                restTimer = if (timer.isRunning) {
                    timer.copy(
                        startedElapsedRealtimeMs = timer.startedElapsedRealtimeMs + pausedElapsed,
                        endElapsedRealtimeMs = timer.endElapsedRealtimeMs + pausedElapsed
                    )
                } else {
                    timer
                }
            )
        }
        syncRestWakeLock()
        scope.launch { healthMetricsManager.resumeTracking() }
    }

    fun addRestSeconds(extraSeconds: Int = 15) {
        if (extraSeconds == 0) return
        _state.update { current ->
            val timer = current.restTimer
            if (!timer.isRunning) return@update current
            current.copy(
                restTimer = timer.adjustedBy(
                    extraSeconds,
                    if (current.isPaused) pauseStartedElapsedMs else SystemClock.elapsedRealtime()
                )
            )
        }
        val current = _state.value
        if (current.restTimer.isRunning && current.restTimer.remainingSeconds == 0) {
            finishRestTimer(current.restTimer, playAlert = true)
        } else {
            syncRestWakeLock()
        }
    }

    fun skipRestTimer() {
        finishRestTimer(_state.value.restTimer, playAlert = false)
    }

    private fun finishRestTimer(timer: RestTimerState, playAlert: Boolean, allowPaused: Boolean = true) {
        val current = _state.claimRestCompletion(timer, allowPaused) ?: return
        syncRestWakeLock()
        val session = current.session ?: return

        val actualRest = timer.actualRestAt(
            if (current.isPaused) pauseStartedElapsedMs else SystemClock.elapsedRealtime()
        )
        if (playAlert) feedback.playRestFinishedAlert(vibrationEnabled.value)

        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            progress.enqueue {
                if (_state.value.session?.sessionId != session.sessionId) return@enqueue
                val updated = checkNotNull(repository.recordActualRestSeconds(
                    sessionId = session.sessionId,
                    movementIndex = timer.completedMovementIndex,
                    setIndex = timer.completedSetIndex,
                    actualRestSeconds = actualRest
                )) { "休息记录保存失败：训练不存在或已结束" }
                _state.update { it.copy(session = updated) }
            }
        }
    }

    /**
     * Ends the workout, stops Health Services & ForegroundService, persists summary, and returns sessionId.
     */
    suspend fun finishWorkout(): String? = progress.withLock {
        val session = _state.value.session ?: return@withLock null
        if (_state.value.isPaused) {
            totalPausedMs += (System.currentTimeMillis() - pauseStartedWallMs).coerceAtLeast(0L)
        }
        stopTicker()
        val healthSummary = healthMetricsManager.stopTracking()
        healthCollectorJob?.cancel()
        healthCollectorJob = null

        withContext(Dispatchers.IO) {
            repository.finishSession(session.sessionId, healthSummary, pausedMillis = totalPausedMs)
        }
        totalPausedMs = 0L
        WorkoutForegroundService.stop(context)
        _state.value = ActiveWorkoutState()
        workoutStart.clear()
        scope.launch { XunjiWorkoutWidget.triggerUpdateAllSafely(context) }
        session.sessionId
    }

    private fun startHealthTracking() {
        healthCollectorJob?.cancel()
        healthCollectorJob = scope.launch {
            launch { healthMetricsManager.startTracking() }
            healthMetricsManager.metrics.collect { live ->
                _state.update { it.copy(healthMetrics = live) }
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            val countdown = RestCountdownHaptics()
            while (isActive) {
                val current = _state.value
                val session = current.session
                if (session != null && !current.isPaused) {
                    val elapsedSec = ((System.currentTimeMillis() - session.startTimeMillis - totalPausedMs) / 1000L)
                        .coerceAtLeast(0L)
                    val timer = current.restTimer

                    if (timer.isRunning) {
                        val remainingSec = timer.remainingAt(SystemClock.elapsedRealtime())

                        if (remainingSec <= 0) {
                            // 归零仅震动，不播放提示音。
                            finishRestTimer(timer, playAlert = true, allowPaused = false)
                            countdown.reset()
                        } else {
                            // 训记的休息提示逻辑：最后 5 秒开始，每 1 秒震动一次
                            _state.update {
                                it.afterRestTick(current, elapsedSec, remainingSec)
                            }
                            if (remainingSec in 1..REST_ENDING_SOON_SECONDS) {
                                val latest = _state.value
                                if (latest.canPlayRestTick(current, remainingSec, SystemClock.elapsedRealtime()) &&
                                    countdown.shouldTick(timer, remainingSec)
                                ) feedback.playCountdownTickHaptic(vibrationEnabled.value)
                            } else {
                                countdown.shouldTick(timer, remainingSec)
                            }
                        }
                    } else {
                        countdown.reset()
                        _state.update {
                            if (it.isPaused || it.session?.sessionId != session.sessionId) it
                            else it.copy(elapsedWorkoutSeconds = elapsedSec)
                        }
                    }
                }
                val latest = _state.value
                delay(
                    if (latest.isPaused) 1_000L
                    else latest.restTimer.nextTickDelayAt(SystemClock.elapsedRealtime())
                )
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
        releaseRestWakeLock()
    }

    /**
     * 组间休息期间持有 PARTIAL_WAKELOCK，确保垂腕熄屏/进入环境模式后 CPU 不休眠，
     * 倒计时按真实时间持续推进并在最后 5 秒和归零时准时震动；休息结束、暂停或训练结束立即释放。
     */
    private fun syncRestWakeLock() {
        val snapshot = _state.value
        val timer = snapshot.restTimer
        if (snapshot.session != null && timer.isRunning && !snapshot.isPaused) {
            val remainingMs = (timer.endElapsedRealtimeMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            val timeoutMs = (remainingMs + REST_WAKELOCK_BUFFER_MS).coerceIn(REST_WAKELOCK_BUFFER_MS, MAX_REST_WAKELOCK_MS)
            synchronized(wakeLockGuard) {
                runCatching { restWakeLock?.acquire(timeoutMs) }
            }
        } else {
            releaseRestWakeLock()
        }
    }

    private fun releaseRestWakeLock() {
        synchronized(wakeLockGuard) {
            runCatching {
                val lock = restWakeLock
                if (lock != null && lock.isHeld) {
                    lock.release()
                }
            }
        }
    }

    private fun findFirstUndoneIndices(session: WorkoutSession): Pair<Int, Int> {
        session.movements.forEachIndexed { mIdx, movement ->
            val sIdx = movement.sets.indexOfFirst { !it.done }
            if (sIdx >= 0) return mIdx to sIdx
        }
        return 0 to 0
    }

}

internal fun ActiveWorkoutState.afterCompletingSet(prefs: UserPreferences, nowElapsed: Long): ActiveWorkoutState {
    val currentSession = session ?: return this
    val movement = currentMovement ?: return this
    val set = currentSet ?: return this
    if (set.done) return this
    val updated = currentSession.copy(movements = currentSession.movements.mapIndexed { m, item ->
        if (m != currentMovementIndex) item else item.copy(sets = item.sets.mapIndexed { s, record ->
            if (s == currentSetIndex) record.copy(done = true) else record
        })
    })
    val allDone = updated.totalSets > 0 && updated.completedSets >= updated.totalSets
    val next = findNextUndoneIndices(updated, currentMovementIndex, currentSetIndex)
    val restSec = movement.restSecondsForSet(set, prefs.defaultRestSeconds, prefs.defaultWarmupRestSeconds)
    return copy(
        session = updated,
        currentMovementIndex = next?.first ?: currentMovementIndex,
        currentSetIndex = next?.second ?: currentSetIndex,
        allSetsCompleted = allDone,
        hasReachedEnd = next == null,
        restTimer = if (allDone || next == null) RestTimerState() else RestTimerState(
            isRunning = true,
            totalSeconds = restSec,
            remainingSeconds = restSec,
            completedMovementIndex = currentMovementIndex,
            completedSetIndex = currentSetIndex,
            startedElapsedRealtimeMs = nowElapsed,
            endElapsedRealtimeMs = nowElapsed + restSec * 1000L
        )
    )
}

internal fun ActiveWorkoutState.afterRestTick(
    snapshot: ActiveWorkoutState,
    elapsedSeconds: Long,
    remainingSeconds: Int
): ActiveWorkoutState =
    if (isPaused || allSetsCompleted || !restTimer.isRunning ||
        session?.sessionId != snapshot.session?.sessionId || restTimer != snapshot.restTimer
    ) this else copy(
        elapsedWorkoutSeconds = elapsedSeconds,
        restTimer = restTimer.copy(remainingSeconds = remainingSeconds)
    )

internal fun ActiveWorkoutState.canPlayRestTick(
    snapshot: ActiveWorkoutState,
    remainingSeconds: Int,
    elapsedMs: Long
): Boolean =
    !isPaused && !allSetsCompleted && session?.sessionId == snapshot.session?.sessionId &&
        restTimer == snapshot.restTimer.copy(remainingSeconds = remainingSeconds) &&
        restTimer.remainingAt(elapsedMs) == remainingSeconds

internal fun MutableStateFlow<ActiveWorkoutState>.claimRestCompletion(
    timer: RestTimerState,
    allowPaused: Boolean
): ActiveWorkoutState? {
    fun ActiveWorkoutState.matches() =
        session != null && timer.isRunning && restTimer == timer && (allowPaused || !isPaused)
    val previous = getAndUpdate { if (it.matches()) it.copy(restTimer = RestTimerState()) else it }
    return previous.takeIf { it.matches() }
}

internal fun findNextUndoneIndices(
    session: WorkoutSession,
    currentMoveIdx: Int,
    currentSetIdx: Int
): Pair<Int, Int>? {
    session.movements.forEachIndexed { movementIndex, movement ->
        if (movementIndex < currentMoveIdx) return@forEachIndexed
        val setIndex = movement.sets.indices.firstOrNull { index ->
            (movementIndex > currentMoveIdx || index > currentSetIdx) && !movement.sets[index].done
        }
        if (setIndex != null) return movementIndex to setIndex
    }
    return null
}

internal fun ActiveWorkoutState.afterSkippingCurrentMovement(): ActiveWorkoutState? {
    val currentSession = session ?: return null
    if (currentSession.endTimeMillis != null) return null
    val movements = currentSession.movements
    if (movements.getOrNull(currentMovementIndex) == null) return null
    val next = findNextUndoneIndices(currentSession, currentMovementIndex, Int.MAX_VALUE)
    val allDone = currentSession.totalSets > 0 && currentSession.completedSets == currentSession.totalSets
    return copy(
        currentMovementIndex = next?.first ?: currentMovementIndex,
        currentSetIndex = next?.second ?: currentSetIndex,
        allSetsCompleted = allDone,
        hasReachedEnd = next == null,
        restTimer = if (next == null) RestTimerState() else restTimer
    )
}

/** 点按立即占锁；结束和休息回写等待同一提交边界。 */
internal class WorkoutProgressCommitter(
    private val scope: CoroutineScope,
    private val onUpdating: (Boolean) -> Unit,
    private val onError: (Throwable?) -> Unit = {}
) {
    private val mutex = Mutex()
    // shortcut: 待写记录只在进程内保留，需要跨进程恢复时改为持久化日志。
    private val pending = ArrayDeque<suspend () -> Unit>()

    fun submit(optimistic: () -> Unit = {}, block: suspend () -> Unit): Boolean {
        if (!mutex.tryLock()) return false
        if (pending.isNotEmpty()) {
            mutex.unlock()
            return false
        }
        onUpdating(true)
        pending.addLast(block)
        optimistic()
        launchDrain()
        return true
    }

    fun retry(): Boolean {
        if (!mutex.tryLock()) return false
        if (pending.isEmpty()) {
            mutex.unlock()
            return false
        }
        onUpdating(true)
        launchDrain()
        return true
    }

    private fun launchDrain() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) { runCatching { drain() } }
        }.invokeOnCompletion {
            onUpdating(false)
            mutex.unlock()
        }
    }

    suspend fun enqueue(block: suspend () -> Unit) = withContext(NonCancellable) {
        mutex.withLock {
            onUpdating(true)
            try {
                pending.addLast(block)
                runCatching { drain() }
            } finally {
                onUpdating(false)
            }
        }
    }

    private suspend fun drain() {
        try {
            while (pending.isNotEmpty()) {
                pending.first().invoke()
                pending.removeFirst()
            }
            onError(null)
        } catch (error: Exception) {
            onError(error)
            throw error
        }
    }

    suspend fun <T> withLock(block: suspend () -> T): T = mutex.withLock {
        onUpdating(true)
        try {
            withContext(NonCancellable) {
                drain()
                block()
            }
        } finally {
            onUpdating(false)
        }
    }
}

/**
 * 准备可取消；落库后必须完成启动尝试，不能被预览页离场截断。
 * shortcut: 失败会话仅在进程内保留，跨进程恢复需另行设计。
 */
internal class WorkoutStartCommitter(
    private val prepare: suspend (WorkoutPlan) -> PreparedWorkoutSession,
    private val persist: suspend (PreparedWorkoutSession) -> WorkoutSession,
    private val activate: (WorkoutSession) -> Unit
) {
    private val mutex = Mutex()
    private var pendingSession: WorkoutSession? = null
    private var activeSession: WorkoutSession? = null

    suspend fun start(plan: WorkoutPlan): WorkoutSession = mutex.withLock {
        activeSession?.takeIf { it.planId == plan.id }?.let { return@withLock it }
        val pending = pendingSession?.takeIf { it.planId == plan.id }
        val prepared = if (pending == null) prepare(plan) else null
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            val session = pending ?: persist(checkNotNull(prepared)).also { pendingSession = it }
            activate(session)
            activeSession = session
            pendingSession = null
            session
        }
    }

    fun clear() {
        activeSession = null
        pendingSession = null
    }
}

/**
 * 组间休息「最后阶段」阈值（秒），对齐训记 App：
 * 从剩余 5 秒起每秒震动一次，归零时仅震动。
 */
private const val REST_ENDING_SOON_SECONDS = 5
private const val REST_WAKELOCK_BUFFER_MS = 15_000L
private const val MAX_REST_WAKELOCK_MS = 15 * 60 * 1000L

private fun ActiveWorkoutState.toStructure(): WorkoutStructure = WorkoutStructure(
    session = session,
    currentMovementIndex = currentMovementIndex,
    currentSetIndex = currentSetIndex,
    isPaused = isPaused,
    isUpdating = isUpdating,
    progressError = progressError,
    hasReachedEnd = hasReachedEnd,
    unfinishedSets = session?.let { it.totalSets - it.completedSets } ?: 0,
    allSetsCompleted = allSetsCompleted,
    isResting = restTimer.isRunning,
    completedSets = session?.completedSets ?: 0,
    totalSets = session?.totalSets ?: 0
)

internal class RestCountdownHaptics {
    private var last: Triple<Int, Int, Int>? = null

    fun shouldTick(timer: RestTimerState, remainingSeconds: Int): Boolean {
        val key = Triple(timer.completedMovementIndex, timer.completedSetIndex, remainingSeconds)
        val changed = key != last
        last = key
        return changed && remainingSeconds in 1..REST_ENDING_SOON_SECONDS
    }

    fun reset() {
        last = null
    }
}
