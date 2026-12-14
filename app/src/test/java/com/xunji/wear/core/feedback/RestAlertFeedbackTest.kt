package com.xunji.wear.core.feedback

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class RestAlertFeedbackTest {
    @Test
    fun restCompletionExposesOnlyVibrationPreference() {
        val completion = RestAlertFeedback::class.java.declaredMethods
            .single { it.name == "playRestFinishedAlert" }
        assertArrayEquals(arrayOf(Boolean::class.javaPrimitiveType), completion.parameterTypes)
    }
}
