package com.xunji.wear.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedPlanDao {

    @Query("SELECT * FROM cached_plans ORDER BY CASE WHEN sourceType = 'TODAY_TRAIN' THEN 0 ELSE 1 END, updatedAtMillis DESC")
    fun observeAllPlans(): Flow<List<CachedPlanEntity>>

    @Query("SELECT * FROM cached_plans WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CachedPlanEntity?

    @Query("SELECT * FROM cached_plans WHERE sourceType = :sourceType")
    suspend fun getBySourceType(sourceType: String): List<CachedPlanEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(plans: List<CachedPlanEntity>)

    @Query("DELETE FROM cached_plans WHERE sourceType = :sourceType AND dateStr != :keepDateStr")
    suspend fun deleteStaleTodayTrains(sourceType: String, keepDateStr: String)

    @Query("DELETE FROM cached_plans WHERE sourceType = 'TODAY_TRAIN' AND dateStr = :dateStr")
    suspend fun deleteTodayTrainsByDate(dateStr: String)

    @Query("DELETE FROM cached_plans WHERE sourceType = 'AGENT_TEMPLATE'")
    suspend fun deleteAllAgentTemplates()

    @Query("DELETE FROM cached_plans WHERE templateId IN (:templateIds)")
    suspend fun deleteTemplatesByIds(templateIds: List<String>)
}

@Dao
interface WorkoutSessionDao {

    @Query("SELECT * FROM workout_sessions WHERE endTimeMillis IS NULL ORDER BY startTimeMillis DESC LIMIT 1")
    fun observeActiveSession(): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_sessions WHERE sessionId = :sessionId LIMIT 1")
    fun observeSession(sessionId: String): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_sessions WHERE syncStatus IN ('PENDING_SYNC', 'SYNC_FAILED') AND endTimeMillis IS NOT NULL")
    suspend fun getPendingSyncSessions(): List<WorkoutSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: WorkoutSessionEntity)

    @Query("UPDATE workout_sessions SET syncStatus = :status, syncMessage = :message WHERE sessionId = :sessionId")
    suspend fun updateSyncStatus(sessionId: String, status: String, message: String?)
}
