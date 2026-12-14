package com.xunji.wear.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlanSourceType {
    TODAY_TRAIN,
    AGENT_TEMPLATE
}

@Serializable
enum class SyncStatus {
    LOCAL_ONLY,
    PENDING_SYNC,
    SYNCING,
    SYNCED,
    SYNC_FAILED
}

@Serializable
data class SuperSetSubItem(
    val name: String,
    val weight: String = "",
    val unit: String = "kg",
    val reps: String = "",
    val selfWeight: Boolean = false
) {
    fun formatSummary(): String {
        val load = when {
            selfWeight -> "自重"
            weight.isNotBlank() -> "$weight$unit"
            else -> ""
        }
        val repPart = if (reps.isNotBlank()) "${reps}次" else ""
        return listOf(name, load, repPart).filter { it.isNotBlank() }.joinToString(" · ")
    }
}

@Serializable
data class WorkoutSetItem(
    val setIndex: Int,
    val weight: String = "",
    val unit: String = "kg",
    val reps: String = "",
    val durationSeconds: Int? = null,
    val selfWeight: Boolean = false,
    val isWarmup: Boolean = false,
    val done: Boolean = false,
    val actualRestSeconds: Int? = null,
    val rpe: String = "",
    val superSetItems: List<SuperSetSubItem> = emptyList()
) {
    val isSuperSetRound: Boolean
        get() = superSetItems.isNotEmpty()

    fun formatTarget(): String {
        if (isSuperSetRound) {
            return "超级组 (${superSetItems.size} 动作)"
        }
        val load = when {
            selfWeight -> "自重"
            weight.isNotBlank() -> "$weight $unit"
            else -> ""
        }
        val repOrTime = when {
            reps.isNotBlank() -> "$reps 次"
            durationSeconds != null && durationSeconds > 0 -> "${durationSeconds} 秒"
            else -> ""
        }
        return listOf(load, repOrTime)
            .filter { it.isNotBlank() }
            .joinToString(" × ")
            .ifBlank { "按计划完成" }
    }
}

@Serializable
data class WorkoutMovementItem(
    val name: String,
    val isSuperSet: Boolean = false,
    val restTimeSeconds: Int? = null,
    val warmupRestTimeSeconds: Int? = null,
    val difficulty: String? = null,
    val sets: List<WorkoutSetItem> = emptyList()
) {
    val totalSets: Int get() = sets.size
    val completedSets: Int get() = sets.count { it.done }
    val isAllDone: Boolean get() = sets.isNotEmpty() && sets.all { it.done }

    fun restSecondsForSet(set: WorkoutSetItem, defaultWorkRest: Int, defaultWarmupRest: Int): Int {
        return if (set.isWarmup) {
            warmupRestTimeSeconds?.takeIf { it > 0 } ?: defaultWarmupRest
        } else {
            restTimeSeconds?.takeIf { it > 0 } ?: defaultWorkRest
        }
    }
}

@Serializable
data class WorkoutPlan(
    val id: String,
    val sourceType: PlanSourceType,
    val title: String,
    val dateStr: String,
    val localId: Long? = null,
    val templateId: String? = null,
    val templateVersion: Int? = null,
    val accentColorHex: String? = null,
    val originalStartMillis: Long? = null,
    val movements: List<WorkoutMovementItem> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val totalMovements: Int get() = movements.size
    val totalSets: Int get() = movements.sumOf { it.totalSets }
    val completedSets: Int get() = movements.sumOf { it.completedSets }
}

@Serializable
data class WorkoutHealthSummary(
    val avgHeartRateBpm: Int? = null,
    val maxHeartRateBpm: Int? = null,
    val minHeartRateBpm: Int? = null,
    val totalCaloriesKcal: Int? = null,
    val heartRateSampleCount: Int = 0
)

@Serializable
data class WorkoutSession(
    val sessionId: String,
    val planId: String,
    val sourceType: PlanSourceType,
    val title: String,
    val dateStr: String,
    val remoteLocalId: Long? = null,
    val startTimeMillis: Long,
    val endTimeMillis: Long? = null,
    val movements: List<WorkoutMovementItem>,
    val healthSummary: WorkoutHealthSummary = WorkoutHealthSummary(),
    val syncStatus: SyncStatus = SyncStatus.LOCAL_ONLY,
    val syncMessage: String? = null,
    val clientRequestId: String
) {
    val totalSets: Int get() = movements.sumOf { it.totalSets }
    val completedSets: Int get() = movements.sumOf { it.completedSets }
    val durationSeconds: Long
        get() {
            val end = endTimeMillis ?: System.currentTimeMillis()
            return ((end - startTimeMillis) / 1000L).coerceAtLeast(0L)
        }
}
