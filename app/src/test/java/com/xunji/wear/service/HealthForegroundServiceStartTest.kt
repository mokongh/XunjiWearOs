package com.xunji.wear.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HealthForegroundServiceStartTest {
    @Test
    fun eitherHealthPermissionAllowsAttemptAndDenialSkipsIt() {
        for (heartRate in listOf(false, true)) {
            for (activity in listOf(false, true)) {
                var attempts = 0
                val started = tryStartHealthForegroundService(heartRate, activity) { attempts++ }
                assertEquals(heartRate || activity, started)
                assertEquals(if (heartRate || activity) 1 else 0, attempts)
            }
        }
    }

    @Test
    fun permissionRevocationDuringStartOrPromotionDegradesWithoutThrowing() {
        assertFalse(tryStartHealthForegroundService(true, false) {
            throw SecurityException("permission revoked")
        })
        assertFalse(tryStartHealthForegroundService(false, true) {
            throw SecurityException("permission revoked")
        })
    }

    @Test(expected = IllegalArgumentException::class)
    fun unrelatedFailuresAreNotHidden() {
        tryStartHealthForegroundService(true, true) {
            throw IllegalArgumentException("invalid notification")
        }
    }
}
