package com.xunji.wear.data.repository

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.xunji.wear.core.security.ApiKeyStore
import com.xunji.wear.data.local.CachedPlanDao
import com.xunji.wear.data.local.CachedPlanEntity
import com.xunji.wear.data.local.WorkoutSessionDao
import com.xunji.wear.data.local.WorkoutSessionEntity
import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.SyncStatus
import com.xunji.wear.data.model.WorkoutHealthSummary
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutPlan
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.data.remote.XunjiApiService
import com.xunji.wear.data.remote.XunjiPayloadMapper
import com.xunji.wear.tile.XunjiWorkoutTileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.TimeUnit

data class RefreshOutcome(
    val todayUpdated: Boolean = false,
    val templatesUpdated: Boolean = false,
    val message: String? = null
)

internal data class PreparedWorkoutSession(
    val session: WorkoutSession,
    val entity: WorkoutSessionEntity
)

/**
 * Offline-first repository for Xunji plans & workout sessions.
 * All active workout progress is persisted locally in Room immediately;
 * network sync runs on demand and via WorkManager with rate-limit compliance.
 */
class XunjiRepository(
    private val context: Context,
    private val apiService: XunjiApiService,
    private val planDao: CachedPlanDao,
    private val sessionDao: WorkoutSessionDao,
    private val apiKeyStore: ApiKeyStore,
    private val json: Json
) {
    private val progressMutex = Mutex()

    @Volatile
    private var lastTodayFetchMs: Long = 0L

    @Volatile
    private var lastTemplateFetchMs: Long = 0L

    @Volatile
    private var nextAllowedUpsertMs: Long = 0L

    // 注意：JSON 解码是 CPU 密集操作，必须 flowOn 到后台，否则会在收集方（Compose 主线程）执行。
    val allPlansFlow: Flow<List<WorkoutPlan>> = planDao.observeAllPlans()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    val activeSessionFlow: Flow<WorkoutSession?> = sessionDao.observeActiveSession()
        .map { it?.toDomain() }
        .flowOn(Dispatchers.Default)

    fun observeSession(sessionId: String): Flow<WorkoutSession?> =
        sessionDao.observeSession(sessionId)
            .map { it?.toDomain() }
            .flowOn(Dispatchers.Default)

    suspend fun getPlanById(planId: String): WorkoutPlan? =
        planDao.getById(planId)?.toDomain()

    suspend fun getSessionById(sessionId: String): WorkoutSession? =
        sessionDao.getSession(sessionId)?.toDomain()

    fun todayDateStr(): String =
        LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    /**
     * Refreshes Today's Trains and Agent Templates while honoring Xunji API rate limits.
     *
     * 网络 + JSON 解析 + 落库前的序列化全部在 IO 线程完成：调用方通常是 Compose 的
     * `LaunchedEffect`（主线程），解析工作不能再落回主线程。
     */
    suspend fun refreshPlans(force: Boolean = false): RefreshOutcome = withContext(Dispatchers.IO) {
        val prefs = apiKeyStore.preferencesFlow.first()
        val today = todayDateStr()
        planDao.deleteStaleTodayTrains(PlanSourceType.TODAY_TRAIN.name, today)

        val errors = mutableListOf<String>()
        var todayUpdated = false
        var templatesUpdated = false

        val now = System.currentTimeMillis()

        // 1. Today's trains (30s rate limit for include_full_data = true)
        if (prefs.trainApiKey.isNotBlank()) {
            if (force || now - lastTodayFetchMs >= 32_000L) {
                runCatching {
                    val resp = apiService.getTrainsByDate(
                        bearerAuth = "Bearer ${prefs.trainApiKey}",
                        body = XunjiPayloadMapper.buildReadTrainsRequest(today, includeFullData = true)
                    )
                    if (resp.isSuccessful && resp.body() != null) {
                        lastTodayFetchMs = System.currentTimeMillis()
                        val plans = XunjiPayloadMapper.parseTrainsResponse(resp.body()!!, today)
                        planDao.deleteTodayTrainsByDate(today)
                        if (plans.isNotEmpty()) {
                            planDao.upsertAll(plans.map { it.toEntity() })
                        }
                        todayUpdated = true
                    } else {
                        val errBody = parseErrorBody(resp.errorBody()?.string())
                        val msg = XunjiPayloadMapper.extractErrorMessage(errBody) ?: "HTTP ${resp.code()}"
                        errors += "今日训练: $msg"
                    }
                }.onFailure { e ->
                    errors += "今日训练网络异常"
                }
            }
        }

        // 2. Agent templates folder
        if (prefs.templateApiKey.isNotBlank()) {
            if (force || now - lastTemplateFetchMs >= 16_000L) {
                runCatching {
                    val cached = planDao.getBySourceType(PlanSourceType.AGENT_TEMPLATE.name)
                    val versionMap = cached.mapNotNull { entity ->
                        val tid = entity.templateId
                        val ver = entity.templateVersion
                        if (tid != null && ver != null) tid to ver else null
                    }.toMap()

                    val resp = apiService.syncAgentTemplates(
                        bearerAuth = "Bearer ${prefs.templateApiKey}",
                        body = XunjiPayloadMapper.buildTemplateSyncRequest(versionMap)
                    )
                    if (resp.isSuccessful && resp.body() != null) {
                        lastTemplateFetchMs = System.currentTimeMillis()
                        val result = XunjiPayloadMapper.parseTemplateSyncResponse(resp.body()!!, today)
                        if (result.folderDeleted) {
                            planDao.deleteAllAgentTemplates()
                        } else {
                            val staleIds = buildSet {
                                addAll(result.deletedTemplateIds)
                                if (result.templateVersions.isNotEmpty()) {
                                    cached.mapNotNull { it.templateId }
                                        .filter { it !in result.templateVersions }
                                        .forEach { add(it) }
                                }
                            }
                            if (staleIds.isNotEmpty()) {
                                planDao.deleteTemplatesByIds(staleIds.toList())
                            }
                            if (result.plans.isNotEmpty()) {
                                planDao.upsertAll(result.plans.map { it.toEntity() })
                            }
                        }
                        templatesUpdated = true
                    } else {
                        val errBody = parseErrorBody(resp.errorBody()?.string())
                        val msg = XunjiPayloadMapper.extractErrorMessage(errBody) ?: "HTTP ${resp.code()}"
                        errors += "Agent 模版: $msg"
                    }
                }.onFailure {
                    errors += "Agent 模版网络异常"
                }
            }
        }

        if (todayUpdated || templatesUpdated) {
            XunjiWorkoutTileService.requestUpdateSafely(context)
        }

        RefreshOutcome(
            todayUpdated = todayUpdated,
            templatesUpdated = templatesUpdated,
            message = errors.takeIf { it.isNotEmpty() }?.joinToString("；")
        )
    }

    /**
     * Prepares the session and JSON before the controller crosses its commit boundary.
     */
    internal fun prepareSessionFromPlan(plan: WorkoutPlan): PreparedWorkoutSession {
        val now = System.currentTimeMillis()
        val session = WorkoutSession(
            sessionId = UUID.randomUUID().toString(),
            planId = plan.id,
            sourceType = plan.sourceType,
            title = plan.title,
            dateStr = todayDateStr(),
            remoteLocalId = plan.localId,
            // 手表端从「现在」开始计时：计划的 originalStartMillis 只用于回写匹配，
            // 直接拿来当会话开始时间会让计时器一上来就显示 1 小时。
            startTimeMillis = now,
            endTimeMillis = null,
            movements = plan.movements,
            healthSummary = WorkoutHealthSummary(),
            syncStatus = SyncStatus.LOCAL_ONLY,
            syncMessage = null,
            clientRequestId = "xunji-wear-${UUID.randomUUID()}"
        )
        return PreparedWorkoutSession(session, session.toEntity())
    }

    internal suspend fun startPreparedSession(prepared: PreparedWorkoutSession): WorkoutSession {
        sessionDao.upsert(prepared.entity)
        return prepared.session
    }

    /**
     * Marks a specific set as completed immediately in Room.
     */
    suspend fun markSetCompleted(
        sessionId: String,
        movementIndex: Int,
        setIndex: Int
    ): WorkoutSession? = progressMutex.withLock {
        val current = getSessionById(sessionId) ?: return@withLock null
        if (current.endTimeMillis != null) return@withLock null
        val updatedMovements = current.movements.mapIndexed { mIdx, movement ->
            if (mIdx != movementIndex) movement
            else movement.copy(
                sets = movement.sets.mapIndexed { sIdx, set ->
                    if (sIdx != setIndex) set else set.copy(done = true)
                }
            )
        }
        val updated = current.copy(movements = updatedMovements)
        sessionDao.upsert(updated.toEntity())
        updated
    }

    /**
     * Records actual rest duration for a completed set.
     */
    suspend fun recordActualRestSeconds(
        sessionId: String,
        movementIndex: Int,
        setIndex: Int,
        actualRestSeconds: Int
    ): WorkoutSession? = progressMutex.withLock {
        val current = getSessionById(sessionId) ?: return@withLock null
        if (current.endTimeMillis != null) return@withLock null
        val updatedMovements = current.movements.mapIndexed { mIdx, movement ->
            if (mIdx != movementIndex) movement
            else movement.copy(
                sets = movement.sets.mapIndexed { sIdx, set ->
                    if (sIdx != setIndex) set else set.copy(actualRestSeconds = actualRestSeconds.coerceAtLeast(1))
                }
            )
        }
        val updated = current.copy(movements = updatedMovements)
        sessionDao.upsert(updated.toEntity())
        updated
    }

    /**
     * Finalizes the local session with heart rate / calorie summary and schedules background sync.
     */
    suspend fun finishSession(
        sessionId: String,
        healthSummary: WorkoutHealthSummary,
        pausedMillis: Long = 0L
    ): WorkoutSession? = progressMutex.withLock {
        val current = getSessionById(sessionId) ?: return@withLock null
        if (current.endTimeMillis != null) return@withLock current
        val prefs = apiKeyStore.preferencesFlow.first()
        val canSync = prefs.trainApiKey.isNotBlank()
        val endMillis = System.currentTimeMillis()

        // Paused time is excluded from the workout duration by moving the start forward,
        // so the real end time stays accurate and end - start equals the active time.
        val adjustedStart = (current.startTimeMillis + pausedMillis.coerceAtLeast(0L))
            .coerceAtMost(endMillis)

        val finished = current.copy(
            startTimeMillis = adjustedStart,
            endTimeMillis = endMillis,
            healthSummary = healthSummary,
            syncStatus = if (canSync) SyncStatus.PENDING_SYNC else SyncStatus.LOCAL_ONLY,
            syncMessage = if (canSync) "等待同步到训记" else "未配置训练 Key，仅本地保存"
        )
        sessionDao.upsert(finished.toEntity())

        if (canSync) {
            enqueueSyncWork(sessionId)
        }
        finished
    }

    /** 启动时补发上次未成功上传的训练（旧任务可能卡在网络约束上）。 */
    suspend fun resyncPendingSessions() {
        sessionDao.getPendingSyncSessions().forEach { enqueueSyncWork(it.sessionId) }
    }

    fun enqueueSyncWork(sessionId: String) {
        // 不要求 VALIDATED 网络：手表 Wi-Fi 常被判为「部分连通」，CONNECTED 约束会让任务永远不运行；
        // 真正没网时请求会失败并由退避重试。
        val constraints = Constraints.Builder().build()
        val request = OneTimeWorkRequestBuilder<SyncWorkoutWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(SyncWorkoutWorker.KEY_SESSION_ID to sessionId))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 50, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "sync_workout_$sessionId",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /**
     * Uploads a completed session to Xunji `api_upsert_trains_for_llm_v2`.
     * Returns true if synced or no retry needed; false if WorkManager should retry later.
     */
    suspend fun syncSessionToRemote(sessionId: String): Boolean {
        val session = getSessionById(sessionId) ?: return true
        val prefs = apiKeyStore.preferencesFlow.first()
        if (prefs.trainApiKey.isBlank()) {
            sessionDao.updateSyncStatus(sessionId, SyncStatus.LOCAL_ONLY.name, "未配置训练 Key")
            return true
        }

        val now = System.currentTimeMillis()
        if (now < nextAllowedUpsertMs) {
            sessionDao.updateSyncStatus(sessionId, SyncStatus.PENDING_SYNC.name, "等待接口限频冷却")
            return false
        }

        sessionDao.updateSyncStatus(sessionId, SyncStatus.SYNCING.name, "正在同步到训记…")
        return runCatching {
            val payload = XunjiPayloadMapper.buildUpsertTrainRequest(session, dryRun = false)
            val resp = apiService.upsertTrains(
                bearerAuth = "Bearer ${prefs.trainApiKey}",
                body = payload
            )
            if (resp.isSuccessful) {
                nextAllowedUpsertMs = System.currentTimeMillis() + 46_000L
                sessionDao.updateSyncStatus(sessionId, SyncStatus.SYNCED.name, "已同步至训记")
                true
            } else {
                val errObj = parseErrorBody(resp.errorBody()?.string())
                val retryAfter = XunjiPayloadMapper.extractRetryAfterMs(errObj)
                if (retryAfter != null && retryAfter > 0) {
                    nextAllowedUpsertMs = System.currentTimeMillis() + retryAfter
                }
                val errMsg = XunjiPayloadMapper.extractErrorMessage(errObj) ?: "同步失败 (${resp.code()})"
                val shouldRetry = resp.code() == 429 || resp.code() >= 500 || retryAfter != null
                sessionDao.updateSyncStatus(
                    sessionId,
                    if (shouldRetry) SyncStatus.PENDING_SYNC.name else SyncStatus.SYNC_FAILED.name,
                    errMsg
                )
                !shouldRetry
            }
        }.getOrElse {
            sessionDao.updateSyncStatus(sessionId, SyncStatus.PENDING_SYNC.name, "网络不可用，稍后自动重试")
            false
        }
    }

    private fun parseErrorBody(raw: String?): JsonObject? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<JsonObject>(raw) }.getOrNull()
    }

    private fun CachedPlanEntity.toDomain(): WorkoutPlan = WorkoutPlan(
        id = id,
        sourceType = PlanSourceType.valueOf(sourceType),
        title = title,
        dateStr = dateStr,
        localId = localId,
        templateId = templateId,
        templateVersion = templateVersion,
        accentColorHex = accentColorHex,
        originalStartMillis = originalStartMillis,
        movements = runCatching { json.decodeFromString<List<WorkoutMovementItem>>(movementsJson) }
            .getOrDefault(emptyList()),
        updatedAtMillis = updatedAtMillis
    )

    private fun WorkoutPlan.toEntity(): CachedPlanEntity = CachedPlanEntity(
        id = id,
        sourceType = sourceType.name,
        title = title,
        dateStr = dateStr,
        localId = localId,
        templateId = templateId,
        templateVersion = templateVersion,
        accentColorHex = accentColorHex,
        originalStartMillis = originalStartMillis,
        movementsJson = json.encodeToString(movements),
        updatedAtMillis = updatedAtMillis
    )

    private fun WorkoutSessionEntity.toDomain(): WorkoutSession = WorkoutSession(
        sessionId = sessionId,
        planId = planId,
        sourceType = PlanSourceType.valueOf(sourceType),
        title = title,
        dateStr = dateStr,
        remoteLocalId = remoteLocalId,
        startTimeMillis = startTimeMillis,
        endTimeMillis = endTimeMillis,
        movements = runCatching { json.decodeFromString<List<WorkoutMovementItem>>(movementsJson) }
            .getOrDefault(emptyList()),
        healthSummary = runCatching { json.decodeFromString<WorkoutHealthSummary>(healthSummaryJson) }
            .getOrDefault(WorkoutHealthSummary()),
        syncStatus = SyncStatus.valueOf(syncStatus),
        syncMessage = syncMessage,
        clientRequestId = clientRequestId
    )

    private fun WorkoutSession.toEntity(): WorkoutSessionEntity = WorkoutSessionEntity(
        sessionId = sessionId,
        planId = planId,
        sourceType = sourceType.name,
        title = title,
        dateStr = dateStr,
        remoteLocalId = remoteLocalId,
        startTimeMillis = startTimeMillis,
        endTimeMillis = endTimeMillis,
        movementsJson = json.encodeToString(movements),
        healthSummaryJson = json.encodeToString(healthSummary),
        syncStatus = syncStatus.name,
        syncMessage = syncMessage,
        clientRequestId = clientRequestId
    )
}
