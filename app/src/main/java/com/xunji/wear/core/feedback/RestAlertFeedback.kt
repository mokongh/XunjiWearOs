package com.xunji.wear.core.feedback

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager

/**
 * Provides distinct haptic waveforms for set completion and rest countdown expiry.
 */
class RestAlertFeedback(private val context: Context) {

    private val vibratorManager =
        context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager

    fun playSetCompletedHaptic(enableVibration: Boolean) {
        if (!enableVibration) return
        val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        vibrate(effect, VibrationAttributes.USAGE_TOUCH)
    }

    fun playCountdownTickHaptic(enableVibration: Boolean) {
        if (!enableVibration) return
        val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        vibrate(effect, VibrationAttributes.USAGE_ALARM)
    }

    /**
     * Strong triple-pulse haptic when rest timer finishes; deliberately silent.
     */
    fun playRestFinishedAlert(enableVibration: Boolean) {
        if (enableVibration) {
            val timings = longArrayOf(0, 180, 110, 180, 110, 320)
            val amplitudes = intArrayOf(0, 220, 0, 220, 0, 255)
            val effect = VibrationEffect.createWaveform(timings, amplitudes, -1)
            vibrate(effect, VibrationAttributes.USAGE_ALARM)
        }
    }

    private fun vibrate(effect: VibrationEffect, usage: Int) {
        runCatching {
            val attrs = VibrationAttributes.Builder()
                .setUsage(usage)
                .build()
            vibratorManager.defaultVibrator.vibrate(effect, attrs)
        }
    }

}
