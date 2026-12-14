package com.xunji.wear.service

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.xunji.wear.MainActivity
import com.xunji.wear.R

/**
 * Foreground service keeping workout timing, rest countdown alerts, and heart rate sampling alive
 * when the user returns to the watch face or enters Ambient Mode.
 */
class WorkoutForegroundService : LifecycleService() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> {
                val promoted = tryStartHealthForegroundService(
                    hasHeartRatePermission(this),
                    hasActivityRecognitionPermission(this)
                ) {
                    val title = intent?.getStringExtra(EXTRA_TITLE) ?: getString(R.string.ongoing_workout_title)
                    ensureChannel()
                    val notification = buildOngoingNotification(title)
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
                    )
                }
                if (!promoted) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_workout_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_workout_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildOngoingNotification(workoutTitle: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(workoutTitle)
            .setContentText(getString(R.string.ongoing_workout_title))
            .setSmallIcon(R.drawable.ic_stat_xunji)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)

        val ongoingStatus = Status.Builder()
            .addTemplate(workoutTitle)
            .build()

        val ongoingActivity = OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_stat_xunji)
            .setTouchIntent(pendingIntent)
            .setStatus(ongoingStatus)
            .build()

        ongoingActivity.apply(applicationContext)
        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "xunji_wear_workout_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_START = "com.xunji.wear.action.START_WORKOUT"
        private const val ACTION_STOP = "com.xunji.wear.action.STOP_WORKOUT"
        private const val EXTRA_TITLE = "extra_title"

        fun start(context: Context, title: String) {
            tryStartHealthForegroundService(
                hasHeartRatePermission(context),
                hasActivityRecognitionPermission(context)
            ) {
                val intent = Intent(context, WorkoutForegroundService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_TITLE, title)
                }
                context.startForegroundService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WorkoutForegroundService::class.java))
        }

        private fun hasHeartRatePermission(context: Context) =
            ContextCompat.checkSelfPermission(context, "android.permission.health.READ_HEART_RATE") ==
                PackageManager.PERMISSION_GRANTED

        private fun hasActivityRecognitionPermission(context: Context) =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
                PackageManager.PERMISSION_GRANTED
    }
}

// 全部拒绝时只在前台训练；启动和升前台分别检查，防止授权撤销竞态导致进程崩溃。
internal fun tryStartHealthForegroundService(
    hasHeartRatePermission: Boolean,
    hasActivityRecognitionPermission: Boolean,
    start: () -> Unit
): Boolean {
    if (!hasHeartRatePermission && !hasActivityRecognitionPermission) return false
    return try {
        start()
        true
    } catch (_: SecurityException) {
        false
    } catch (_: ForegroundServiceStartNotAllowedException) {
        false
    }
}
