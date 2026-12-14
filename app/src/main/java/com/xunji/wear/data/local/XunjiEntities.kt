package com.xunji.wear.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_plans")
data class CachedPlanEntity(
    @PrimaryKey val id: String,
    val sourceType: String,
    val title: String,
    val dateStr: String,
    val localId: Long?,
    val templateId: String?,
    val templateVersion: Int?,
    val accentColorHex: String?,
    val originalStartMillis: Long?,
    val movementsJson: String,
    val updatedAtMillis: Long
)

@Entity(tableName = "workout_sessions")
data class WorkoutSessionEntity(
    @PrimaryKey val sessionId: String,
    val planId: String,
    val sourceType: String,
    val title: String,
    val dateStr: String,
    val remoteLocalId: Long?,
    val startTimeMillis: Long,
    val endTimeMillis: Long?,
    val movementsJson: String,
    val healthSummaryJson: String,
    val syncStatus: String,
    val syncMessage: String?,
    val clientRequestId: String
)
