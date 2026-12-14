package com.xunji.wear.ui.navigation

import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.xunji.wear.AppContainer
import com.xunji.wear.data.model.WorkoutPlan
import com.xunji.wear.ui.home.HomeScreen
import com.xunji.wear.ui.preview.PlanPreviewContent
import com.xunji.wear.ui.preview.PlanPreviewScreen
import com.xunji.wear.ui.preview.PlanMovementsScreen
import com.xunji.wear.ui.setup.ApiConfigScreen
import com.xunji.wear.ui.setup.SettingsScreen
import com.xunji.wear.ui.summary.WorkoutSummaryScreen
import com.xunji.wear.ui.workout.WorkoutScreen

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val API_CONFIG = "settings/api_config"
    const val PREVIEW = "preview/{planId}"
    const val PLAN_MOVEMENTS = "preview/{planId}/movements"
    const val WORKOUT = "workout"
    const val SUMMARY = "summary/{sessionId}"

    fun preview(planId: String) = "preview/${Uri.encode(planId)}"
    fun planMovements(planId: String) = "${preview(planId)}/movements"
    fun summary(sessionId: String) = "summary/${Uri.encode(sessionId)}"
}

sealed interface LaunchTarget {
    data object ResumeWorkout : LaunchTarget
    data class OpenPlan(val planId: String) : LaunchTarget
}

@Composable
fun XunjiWearRoot(
    container: AppContainer,
    isAmbient: Boolean,
    ambientBurnInTick: Int,
    launchTarget: LaunchTarget? = null,
    onLaunchTargetConsumed: () -> Unit = {}
) {
    val navController = rememberSwipeDismissableNavController()
    // 点击开始训练后，保持预览页的 Loading indicator 覆层在原位持续播放，
    // 待底层训练中界面完成首帧布局和绘制后再平滑淡出过渡，彻底消除黑屏与卡顿跳变。
    var startingOverlayPlan by remember { mutableStateOf<WorkoutPlan?>(null) }
    var workoutReadyForReveal by remember { mutableStateOf(false) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(startingOverlayPlan, workoutReadyForReveal) {
        if (startingOverlayPlan != null && workoutReadyForReveal) {
            overlayAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
            )
            startingOverlayPlan = null
            workoutReadyForReveal = false
            overlayAlpha.snapTo(1f)
        }
    }

    LaunchedEffect(launchTarget) {
        when (val target = launchTarget) {
            null -> Unit
            LaunchTarget.ResumeWorkout -> {
                if (container.workoutController.currentStructure().session != null) {
                    navController.navigate(Routes.WORKOUT) {
                        popUpTo(Routes.HOME) { inclusive = false }
                        launchSingleTop = true
                    }
                }
                onLaunchTargetConsumed()
            }
            is LaunchTarget.OpenPlan -> {
                navController.navigate(Routes.preview(target.planId)) {
                    popUpTo(Routes.HOME) { inclusive = false }
                    launchSingleTop = true
                }
                onLaunchTargetConsumed()
            }
        }
    }

    AppScaffold(
        timeText = {
            if (!isAmbient) {
                TimeText()
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            SwipeDismissableNavHost(
                navController = navController,
                startDestination = Routes.HOME
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        repository = container.repository,
                        apiKeyStore = container.apiKeyStore,
                        workoutController = container.workoutController,
                        onSelectPlan = { planId ->
                            navController.navigate(Routes.preview(planId))
                        },
                        onResumeActiveWorkout = {
                            navController.navigate(Routes.WORKOUT)
                        },
                        onOpenSettings = {
                            navController.navigate(Routes.SETTINGS)
                        }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        apiKeyStore = container.apiKeyStore,
                        onOpenApiConfig = {
                            navController.navigate(Routes.API_CONFIG)
                        },
                        onDone = { navController.popBackStack() }
                    )
                }

                composable(Routes.API_CONFIG) {
                    ApiConfigScreen(
                        apiKeyStore = container.apiKeyStore,
                        repository = container.repository,
                        onDone = { navController.popBackStack() }
                    )
                }

                composable(Routes.PREVIEW) { backStackEntry ->
                    val planId = backStackEntry.arguments?.getString("planId")
                        ?.let { Uri.decode(it) }
                        .orEmpty()
                    PlanPreviewScreen(
                        planId = planId,
                        isAmbient = isAmbient,
                        repository = container.repository,
                        workoutController = container.workoutController,
                        onWorkoutStarted = { startedPlan ->
                            workoutReadyForReveal = false
                            startingOverlayPlan = startedPlan
                            navController.navigate(Routes.WORKOUT) {
                                popUpTo(Routes.HOME) { inclusive = false }
                            }
                        },
                        onOpenSettings = {
                            navController.navigate(Routes.SETTINGS)
                        },
                        onOpenMovements = {
                            navController.navigate(Routes.planMovements(planId))
                        }
                    )
                }

                composable(Routes.PLAN_MOVEMENTS) { backStackEntry ->
                    val planId = backStackEntry.arguments?.getString("planId")
                        ?.let { Uri.decode(it) }
                        .orEmpty()
                    PlanMovementsScreen(
                        planId = planId,
                        repository = container.repository,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.WORKOUT) {
                    WorkoutScreen(
                        workoutController = container.workoutController,
                        isAmbient = isAmbient,
                        ambientBurnInOffsetPx = ambientBurnInTick,
                        onFirstFrameReady = { workoutReadyForReveal = true },
                        onWorkoutFinished = { sessionId ->
                            startingOverlayPlan = null
                            workoutReadyForReveal = false
                            navController.navigate(Routes.summary(sessionId)) {
                                popUpTo(Routes.HOME) { inclusive = false }
                            }
                        }
                    )
                }

                composable(Routes.SUMMARY) { backStackEntry ->
                    val sessionId = backStackEntry.arguments?.getString("sessionId")
                        ?.let { Uri.decode(it) }
                        .orEmpty()
                    WorkoutSummaryScreen(
                        sessionId = sessionId,
                        repository = container.repository,
                        apiKeyStore = container.apiKeyStore,
                        isAmbient = isAmbient,
                        onDone = {
                            navController.popBackStack(Routes.HOME, inclusive = false)
                        }
                    )
                }
            }

            startingOverlayPlan?.let { plan ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val a = overlayAlpha.value
                            alpha = a
                            val s = 0.96f + 0.04f * a
                            scaleX = s
                            scaleY = s
                        }
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    PlanPreviewContent(
                        plan = plan,
                        isStarting = true,
                        isAmbient = isAmbient,
                        onStartClick = {},
                        onOpenSettings = {},
                        onOpenMovements = {}
                    )
                }
            }
        }
    }
}
