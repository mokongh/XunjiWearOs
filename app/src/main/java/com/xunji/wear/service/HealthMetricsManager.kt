package com.xunji.wear.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.health.services.client.ExerciseUpdateCallback
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.ExerciseConfig
import androidx.health.services.client.data.ExerciseLapSummary
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.ExerciseUpdate
import com.xunji.wear.data.model.WorkoutHealthSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlin.math.roundToInt

data class LiveHealthMetrics(
    val currentHeartRateBpm: Int? = null,
    val avgHeartRateBpm: Int? = null,
    val maxHeartRateBpm: Int? = null,
    val minHeartRateBpm: Int? = null,
    val totalCaloriesKcal: Int = 0,
    val sampleCount: Int = 0,
    val isTracking: Boolean = false
) {
    fun toSummary(): WorkoutHealthSummary = WorkoutHealthSummary(
        avgHeartRateBpm = avgHeartRateBpm,
        maxHeartRateBpm = maxHeartRateBpm,
        minHeartRateBpm = minHeartRateBpm,
        totalCaloriesKcal = totalCaloriesKcal.takeIf { it > 0 },
        heartRateSampleCount = sampleCount
    )
}

/**
 * Manages real-time heart rate and calorie tracking via Wear OS Health Services ExerciseClient.
 * Gracefully degrades if heart rate permission is missing or the sensor is unavailable.
 */
class HealthMetricsManager(private val context: Context) {

    private val exerciseClient = HealthServices.getClient(context).exerciseClient

    private val _metrics = MutableStateFlow(LiveHealthMetrics())
    val metrics: StateFlow<LiveHealthMetrics> = _metrics.asStateFlow()

    private var heartRateSum: Double = 0.0
    private var heartRateSamples: Int = 0
    private var maxHr: Int? = null
    private var minHr: Int? = null

    private val callback = object : ExerciseUpdateCallback {
        override fun onExerciseUpdateReceived(update: ExerciseUpdate) {
            val latestMetrics = update.latestMetrics

            val hrPoints = latestMetrics.getData(DataType.HEART_RATE_BPM)
            val latestHr = hrPoints.lastOrNull()?.value?.roundToInt()?.takeIf { it in 30..240 }
            if (latestHr != null) {
                heartRateSum += latestHr
                heartRateSamples += 1
                maxHr = maxOf(maxHr ?: latestHr, latestHr)
                minHr = minOf(minHr ?: latestHr, latestHr)
            }

            val totalCalories = latestMetrics.getData(DataType.CALORIES_TOTAL)
                ?.total
                ?.roundToInt()

            _metrics.update { current ->
                current.copy(
                    currentHeartRateBpm = latestHr ?: current.currentHeartRateBpm,
                    avgHeartRateBpm = if (heartRateSamples > 0) (heartRateSum / heartRateSamples).roundToInt() else current.avgHeartRateBpm,
                    maxHeartRateBpm = maxHr ?: current.maxHeartRateBpm,
                    minHeartRateBpm = minHr ?: current.minHeartRateBpm,
                    totalCaloriesKcal = totalCalories ?: current.totalCaloriesKcal,
                    sampleCount = heartRateSamples,
                    isTracking = true
                )
            }
        }

        override fun onLapSummaryReceived(lapSummary: ExerciseLapSummary) = Unit
        override fun onRegistered() = Unit
        override fun onRegistrationFailed(throwable: Throwable) {
            _metrics.update { it.copy(isTracking = false) }
        }

        override fun onAvailabilityChanged(dataType: DataType<*, *>, availability: Availability) = Unit
    }

    fun hasHeartRatePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, "android.permission.health.READ_HEART_RATE") ==
            PackageManager.PERMISSION_GRANTED

    suspend fun startTracking() {
        resetCounters()
        if (!hasHeartRatePermission()) return

        runCatching {
            val capabilities = exerciseClient.getCapabilitiesAsync().await()
            val strengthCaps = capabilities.getExerciseTypeCapabilities(ExerciseType.STRENGTH_TRAINING)
            val supportedTypes = buildSet {
                if (DataType.HEART_RATE_BPM in strengthCaps.supportedDataTypes) {
                    add(DataType.HEART_RATE_BPM)
                }
                if (DataType.CALORIES_TOTAL in strengthCaps.supportedDataTypes) {
                    add(DataType.CALORIES_TOTAL)
                }
            }
            if (supportedTypes.isEmpty()) return

            val config = ExerciseConfig.builder(ExerciseType.STRENGTH_TRAINING)
                .setDataTypes(supportedTypes)
                .setIsAutoPauseAndResumeEnabled(false)
                .build()

            exerciseClient.setUpdateCallback(callback)
            exerciseClient.startExerciseAsync(config).await()
            _metrics.update { it.copy(isTracking = true) }
        }
    }

    suspend fun pauseTracking() {
        runCatching { exerciseClient.pauseExerciseAsync().await() }
    }

    suspend fun resumeTracking() {
        runCatching { exerciseClient.resumeExerciseAsync().await() }
    }

    suspend fun stopTracking(): WorkoutHealthSummary {
        val summary = _metrics.value.toSummary()
        runCatching {
            exerciseClient.endExerciseAsync().await()
        }
        runCatching {
            exerciseClient.clearUpdateCallbackAsync(callback).await()
        }
        _metrics.update { it.copy(isTracking = false) }
        return summary
    }

    private fun resetCounters() {
        heartRateSum = 0.0
        heartRateSamples = 0
        maxHr = null
        minHr = null
        _metrics.value = LiveHealthMetrics()
    }
}
