package com.xunji.wear

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.wear.ambient.AmbientLifecycleObserver
import com.xunji.wear.core.theme.XunjiWearTheme
import com.xunji.wear.ui.navigation.LaunchTarget
import com.xunji.wear.ui.navigation.XunjiWearRoot

class MainActivity : ComponentActivity() {

    private var isAmbient by mutableStateOf(false)
    private var ambientBurnInTick by mutableIntStateOf(0)
    private var pendingLaunchTarget by mutableStateOf<LaunchTarget?>(null)

    private val ambientCallback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            isAmbient = true
            ambientBurnInTick += 1
        }

        override fun onUpdateAmbient() {
            ambientBurnInTick += 1
        }

        override fun onExitAmbient() {
            isAmbient = false
        }
    }

    private lateinit var ambientObserver: AmbientLifecycleObserver

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        ambientObserver = AmbientLifecycleObserver(this, ambientCallback)
        lifecycle.addObserver(ambientObserver)
        pendingLaunchTarget = parseLaunchTarget(intent)

        val container = (application as XunjiWearApp).container

        setContent {
            XunjiWearTheme {
                XunjiWearRoot(
                    container = container,
                    isAmbient = isAmbient,
                    ambientBurnInTick = ambientBurnInTick,
                    launchTarget = pendingLaunchTarget,
                    onLaunchTargetConsumed = { pendingLaunchTarget = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseLaunchTarget(intent)?.let { pendingLaunchTarget = it }
    }

    private fun parseLaunchTarget(intent: Intent?): LaunchTarget? {
        if (intent == null) return null
        if (intent.getBooleanExtra(EXTRA_RESUME_WORKOUT, false)) {
            return LaunchTarget.ResumeWorkout
        }
        val planId = intent.getStringExtra(EXTRA_OPEN_PLAN_ID)?.takeIf { it.isNotBlank() }
        if (planId != null) {
            return LaunchTarget.OpenPlan(planId)
        }
        return null
    }

    companion object {
        const val EXTRA_OPEN_PLAN_ID = "com.xunji.wear.extra.OPEN_PLAN_ID"
        const val EXTRA_RESUME_WORKOUT = "com.xunji.wear.extra.RESUME_WORKOUT"

        fun createOpenPlanIntent(context: Context, planId: String): Intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_PLAN_ID, planId)
            }

        fun createResumeWorkoutIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_RESUME_WORKOUT, true)
            }

        fun createOpenHomeIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
    }
}
