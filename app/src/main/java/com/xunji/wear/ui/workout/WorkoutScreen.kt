package com.xunji.wear.ui.workout

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.AnchorType
import androidx.wear.compose.foundation.CurvedDirection
import androidx.wear.compose.foundation.curvedComposable
import androidx.wear.compose.foundation.curvedRow
import androidx.wear.compose.material3.curvedText
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.PagerDefaults
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.PagerScaffoldDefaults
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwipeToDismissBox
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.xunji.wear.core.theme.CompletionEdgePulse
import com.xunji.wear.core.theme.LeftEdgeGauge
import com.xunji.wear.core.theme.PulsingHeartIcon
import com.xunji.wear.core.theme.SpectrumCountdownArc
import com.xunji.wear.core.theme.StatusPill
import com.xunji.wear.core.theme.XunjiWearTheme
import com.xunji.wear.core.theme.heartRateBand
import com.xunji.wear.core.theme.heartRateGaugeProgress
import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.data.model.WorkoutSetItem
import com.xunji.wear.service.RestTimerState
import com.xunji.wear.service.WorkoutSessionController
import com.xunji.wear.service.WorkoutStructure
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Page index of the primary workout view inside the pager (swipe left to reach the controls). */
private const val PAGE_WORKOUT = 0
private const val PAGE_CONTROLS = 1
private const val PAGE_COUNT = 2

@Composable
fun WorkoutScreen(
    workoutController: WorkoutSessionController,
    isAmbient: Boolean,
    ambientBurnInOffsetPx: Int,
    onFirstFrameReady: () -> Unit = {},
    onWorkoutFinished: (String) -> Unit
) {
    // 通知上层覆层：训练页已完成首两帧布局与绘制，可平滑淡出 Loading indicator。
    val latestOnFirstFrameReady = rememberUpdatedState(onFirstFrameReady)
    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        latestOnFirstFrameReady.value()
    }
    // 只订阅「结构」变化；首帧同步取当前结构，避免首次进入训练页时短暂空白。
    val initialStructure = remember(workoutController) { workoutController.currentStructure() }
    val structure by workoutController.structure.collectAsStateWithLifecycle(
        initialValue = initialStructure
    )
    val scope = rememberCoroutineScope()
    val caloriesFlow = remember(workoutController) {
        // shortcut: 仅有整体追踪状态，保留原始零值；接入单项可用状态后再区分缺失热量。
        workoutController.state.map {
            it.healthMetrics.totalCaloriesKcal.takeIf { _ -> it.healthMetrics.isTracking }
        }.distinctUntilChanged()
    }
    val pagerState = rememberPagerState(pageCount = { PAGE_COUNT })
    var showFinishConfirm by remember { mutableStateOf(false) }
    var showMovementPicker by remember { mutableStateOf(false) }
    var isLocked by remember { mutableStateOf(false) }
    var autoFinishTriggered by remember(structure.session?.sessionId) { mutableStateOf(false) }
    var completionPulseKey by remember { mutableIntStateOf(0) }
    var observedCompletedSets by remember(structure.session?.sessionId) {
        mutableIntStateOf(structure.completedSets)
    }
    LaunchedEffect(structure.completedSets) {
        if (!isAmbient && structure.completedSets > observedCompletedSets) completionPulseKey += 1
        observedCompletedSets = structure.completedSets
    }
    LaunchedEffect(isAmbient) {
        if (isAmbient) completionPulseKey = 0
    }
    // 全部组次完成后不再停留中间确认页，待提交落库后直接结束并跳转回顾页。
    LaunchedEffect(structure.session?.sessionId, structure.allSetsCompleted, structure.isUpdating) {
        if (structure.session != null && structure.allSetsCompleted && !structure.isUpdating && !autoFinishTriggered) {
            autoFinishTriggered = true
            val finishedId = workoutController.finishWorkout()
            if (finishedId != null) onWorkoutFinished(finishedId)
        }
    }

    if (isAmbient) {
        AmbientWorkoutView(
            structure = structure,
            elapsedMinutes = workoutController.elapsedMinutes,
            restTimerFlow = workoutController.restTimerState,
            heartRateFlow = workoutController.heartRate,
            burnInOffsetDp = (ambientBurnInOffsetPx % 5) - 2
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (!structure.hasReachedEnd || structure.unfinishedSets == 0) WorkoutPagerContent(
            structure = structure,
            elapsedSecondsFlow = workoutController.elapsedSeconds,
            heartRateFlow = workoutController.heartRate,
            caloriesFlow = caloriesFlow,
            restTimerFlow = workoutController.restTimerState,
            pagerState = pagerState,
            onCompleteSet = { workoutController.completeCurrentSet() },
            onSkipMovement = { workoutController.skipCurrentMovement() },
            onAdd15Sec = { workoutController.addRestSeconds(15) },
            onSubtract15Sec = { workoutController.addRestSeconds(-15) },
            onSkipRest = { workoutController.skipRestTimer() },
            onTogglePause = {
                if (structure.isPaused) {
                    workoutController.resumeWorkout()
                } else {
                    workoutController.pauseWorkout()
                }
                scope.launch { pagerState.animateScrollToPage(PAGE_WORKOUT) }
            },
            onResume = { workoutController.resumeWorkout() },
            onRequestFinish = { showFinishConfirm = true },
            onLock = {
                isLocked = true
                scope.launch { pagerState.scrollToPage(PAGE_WORKOUT) }
            },
            onOpenMovements = {
                completionPulseKey = 0
                scope.launch { pagerState.scrollToPage(PAGE_WORKOUT) }
                showMovementPicker = true
            }
        )

        CompletionEdgePulse(triggerKey = completionPulseKey)

        if (isLocked) {
            WaterLockOverlay(onUnlock = { isLocked = false })
        }

        AnimatedVisibility(
            visible = showMovementPicker,
            enter = fadeIn(tween(180)) + scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.94f),
            exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.96f)
        ) {
            SwipeToDismissBox(
                onDismissed = { showMovementPicker = false },
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            ) { isBackground ->
                if (!isBackground) {
                    MovementPickerOverlay(
                        structure = structure,
                        onSelect = { idx ->
                            workoutController.selectMovement(idx)
                            scope.launch { pagerState.scrollToPage(PAGE_WORKOUT) }
                            showMovementPicker = false
                        },
                        onClose = { showMovementPicker = false }
                    )
                }
            }
        }
    }

    // 只在需要时组合对话框：避免训练页常驻一个额外的 Dialog 窗口（会多一层合成与焦点管理）。
    // 首次组合先 visible=false，下一帧再置真，保证显示动画正常触发。
    WorkoutFinishDialog(
        structure = structure,
        requested = showFinishConfirm,
        onDismiss = {
            showFinishConfirm = false
            workoutController.dismissEndPrompt()
        },
        onContinue = {
            showFinishConfirm = false
            workoutController.dismissEndPrompt()
            if (structure.hasReachedEnd && structure.unfinishedSets > 0) {
                completionPulseKey = 0
                scope.launch { pagerState.scrollToPage(PAGE_WORKOUT) }
                showMovementPicker = true
            }
        },
        onFinish = {
            showFinishConfirm = false
            if (!autoFinishTriggered) {
                autoFinishTriggered = true
                scope.launch {
                    val finishedId = workoutController.finishWorkout()
                    if (finishedId != null) onWorkoutFinished(finishedId)
                }
            }
        }
    )
}

@Composable
internal fun WorkoutFinishDialog(
    structure: WorkoutStructure,
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
    onFinish: () -> Unit,
    requested: Boolean = true
) {
    if (!requested && !(structure.hasReachedEnd && structure.unfinishedSets > 0)) return
    // 完成或空计划无需确认；未完成时，只有明确点击确认才结束。
    if (structure.unfinishedSets == 0) {
        LaunchedEffect(structure.isUpdating) {
            if (!structure.isUpdating) onFinish()
        }
        return
    }
    var visible by remember { mutableStateOf(false) }
    var answered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    AlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FitnessCenter, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                }
                Text(if (structure.hasReachedEnd) "本次训练已结束" else "训练进行中",
                    style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                Text("还有 ${structure.unfinishedSets} 组未完成",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp))
                Text("是否结束训练", style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center)
            }
        },
        transformationSpec = rememberTransformationSpec(),
        dismissButton = {
            FilledTonalIconButton(
                onClick = {
                    if (!answered) {
                        answered = true
                        onContinue()
                    }
                },
                enabled = !structure.isUpdating && !answered,
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Transparent),
                modifier = Modifier.size(52.dp).background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(18.dp))
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "取消结束，继续训练")
            }
        },
        confirmButton = {
            FilledIconButton(
                onClick = {
                    if (!answered) {
                        answered = true
                        onFinish()
                    }
                },
                enabled = !structure.isUpdating && !answered,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onPrimary),
                modifier = Modifier.size(80.dp, 72.dp).background(MaterialTheme.colorScheme.primary, TiltedPillShape)
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "确认结束训练")
            }
        }
    )
}

/**
 * Two-page workout layout modelled on the system Exercise app:
 * page 0 shows the live workout, swiping left reveals the controls page.
 */
@Composable
private fun WorkoutPagerContent(
    structure: WorkoutStructure,
    elapsedSecondsFlow: Flow<Long>,
    heartRateFlow: Flow<Int?>,
    caloriesFlow: Flow<Int?>,
    restTimerFlow: Flow<RestTimerState>,
    pagerState: PagerState,
    onCompleteSet: () -> Unit,
    onSkipMovement: () -> Unit,
    onAdd15Sec: () -> Unit,
    onSubtract15Sec: () -> Unit,
    onSkipRest: () -> Unit,
    onTogglePause: () -> Unit,
    onResume: () -> Unit,
    onRequestFinish: () -> Unit,
    onLock: () -> Unit,
    onOpenMovements: () -> Unit
) {
    val motion = MaterialTheme.motionScheme
    HorizontalPagerScaffold(pagerState = pagerState) {
        HorizontalPager(
            state = pagerState,
            flingBehavior = PagerDefaults.snapFlingBehavior(
                state = pagerState,
                maxFlingPages = 1,
                snapPositionalThreshold = PagerScaffoldDefaults.HighSnapPositionalThreshold,
                snapAnimationSpec = motion.defaultSpatialSpec()
            ),
            rotaryScrollableBehavior = null
        ) { page ->
            if (page == PAGE_WORKOUT) {
                AnimatedContent(
                    targetState = structure.isResting,
                    transitionSpec = {
                        (fadeIn(tween(220, delayMillis = 40, easing = FastOutSlowInEasing)) +
                            scaleIn(tween(260, easing = FastOutSlowInEasing), initialScale = 0.94f))
                            .togetherWith(
                                fadeOut(tween(140, easing = LinearEasing)) +
                                    scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 1.04f)
                            )
                    },
                    label = "WorkoutOrRestTransition"
                ) { isResting ->
                    if (isResting) {
                        RestCountdownView(
                            structure = structure,
                            restTimerFlow = restTimerFlow,
                            heartRateFlow = heartRateFlow,
                            onAdd15Sec = onAdd15Sec,
                            onSubtract15Sec = onSubtract15Sec,
                            onSkipRest = onSkipRest,
                            onResume = onResume
                        )
                    } else {
                        ActiveSetView(
                            structure = structure,
                            elapsedSecondsFlow = elapsedSecondsFlow,
                            heartRateFlow = heartRateFlow,
                            caloriesFlow = caloriesFlow,
                            onCompleteSet = onCompleteSet,
                            onSkipMovement = onSkipMovement,
                            onResume = onResume,
                            onRequestFinish = onRequestFinish, onOpenMovements = onOpenMovements
                        )
                    }
                }
            } else {
                WorkoutControlsPage(
                    isPaused = structure.isPaused,
                    isUpdating = structure.isUpdating,
                    onFinish = onRequestFinish,
                    onTogglePause = onTogglePause,
                    onLock = onLock,
                    onOpenMovements = onOpenMovements
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Page 0: live workout
// ---------------------------------------------------------------------------------------------

@Composable
internal fun ActiveSetView(
    structure: WorkoutStructure,
    elapsedSecondsFlow: Flow<Long>,
    heartRateFlow: Flow<Int?>,
    onCompleteSet: () -> Unit,
    onSkipMovement: () -> Unit,
    onResume: () -> Unit,
    onRequestFinish: () -> Unit,
    onOpenMovements: () -> Unit,
    caloriesFlow: Flow<Int?> = flowOf(null)
) {
    val movement = structure.currentMovement
    val set = structure.currentSet
    val scrollState = rememberScrollState()
    LaunchedEffect(structure.session?.sessionId, structure.currentMovementIndex,
        structure.currentSetIndex, structure.hasReachedEnd, structure.allSetsCompleted) {
        scrollState.scrollTo(0)
    }
    ScreenScaffold(scrollState = scrollState, timeText = {}, contentPadding = PaddingValues(0.dp)) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val compact = maxWidth < 210.dp
            val isEmptyPlan = structure.hasReachedEnd && structure.totalSets == 0
            val dashboard = !isEmptyPlan && (!structure.hasReachedEnd || structure.allSetsCompleted) && movement != null && set != null
            val fontScale = LocalDensity.current.fontScale
            val headerHeight = (16.dp * fontScale + if (fontScale > 1.0f) 0.dp else 18.dp)
                .coerceAtLeast(if (compact) 24.dp else 28.dp)
            val dashboardTop = (maxHeight * 0.5f - headerHeight - 28.dp)
                .coerceAtLeast(maxHeight * 0.13f)
            ActiveSetBody(
                structure = structure,
                elapsedSecondsFlow = elapsedSecondsFlow,
                heartRateFlow = heartRateFlow,
                movement = movement,
                set = set,
                onCompleteSet = onCompleteSet,
                onSkipMovement = onSkipMovement,
                onResume = onResume,
                onRequestFinish = onRequestFinish,
                onOpenMovements = onOpenMovements,
                scrollState = scrollState,
                compact = compact,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (dashboard) { if (compact) 22.dp else 28.dp } else maxWidth * 0.22f)
                    .padding(top = if (dashboard) dashboardTop else maxHeight * 0.20f,
                        bottom = maxHeight * if (dashboard) 0.04f else 0.08f)
            )
            if (dashboard) {
                WorkoutEdgeMetrics(structure, caloriesFlow, minOf(maxWidth, maxHeight))
            }
        }
    }
}

private data class WorkoutEdgeMetric(
    val startAngle: Float,
    val endAngle: Float,
    val icon: ImageVector,
    val value: String
)

@Composable
private fun WorkoutEdgeMetrics(
    structure: WorkoutStructure,
    caloriesFlow: Flow<Int?>,
    containerDiameter: androidx.compose.ui.unit.Dp
) {
    val calories by caloriesFlow.collectAsStateWithLifecycle(initialValue = null)
    val movement = structure.currentMovement
    val set = structure.currentSet
    val edgeFontSize = with(LocalDensity.current) { 11.dp.toSp() }
    val edgeLineHeight = with(LocalDensity.current) { 12.dp.toSp() }
    val color = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val radius = containerDiameter / 2 - 10.dp
    val target = when {
        set == null -> "--"
        set.reps.isNotBlank() -> "--/${set.reps}"
        set.durationSeconds != null -> "${set.durationSeconds}s"
        else -> "--"
    }
    val metrics = listOf(
        WorkoutEdgeMetric(206f, 257f, Icons.Rounded.Layers, "${movement?.completedSets ?: 0}/${movement?.totalSets ?: 0}"),
        WorkoutEdgeMetric(103f, 152f, Icons.Rounded.Repeat, target),
        WorkoutEdgeMetric(13f, 63f, Icons.Rounded.Checklist, "${structure.completedSets}/${structure.totalSets}"),
        WorkoutEdgeMetric(297f, 347f, Icons.Rounded.LocalFireDepartment, calories?.toString() ?: "--")
    )
    metrics.forEachIndexed { index, metric ->
        val value = metric.value
        val description = when (index) {
            0 -> "动作 ${movement?.completedSets ?: 0}/${movement?.totalSets ?: 0}组"
            1 -> if (set?.reps?.isNotBlank() == true) "目标 ${set.reps}次，实际次数未采集"
                else "目标时长 $value"
            2 -> "总计 ${structure.completedSets}/${structure.totalSets}组"
            else -> "热量 ${calories?.toString() ?: "未获取"}千卡"
        }
        val progress = when {
            index == 0 && movement != null && movement.totalSets > 0 ->
                movement.completedSets.toFloat() / movement.totalSets
            index == 2 && structure.totalSets > 0 ->
                structure.completedSets.toFloat() / structure.totalSets
            else -> null
        }
        val currentProgress = rememberUpdatedState(progress)
        // 底部两弧从靠近标签的端点起填，与原型方向一致。
        val reverseArc = metric.startAngle < 180f
        CircularProgressIndicator(
            progress = { currentProgress.value ?: 0f },
            modifier = Modifier.fillMaxSize().padding(7.dp)
                .graphicsLayer { scaleX = if (reverseArc) -1f else 1f }.clearAndSetSemantics {},
            startAngle = if (reverseArc) 180f - metric.endAngle else metric.startAngle,
            endAngle = if (reverseArc) 180f - metric.startAngle else metric.endAngle,
            strokeWidth = 6.dp,
            colors = ProgressIndicatorDefaults.colors(
                indicatorColor = color,
                trackColor = trackColor
            )
        )
        // 标签中心落在进度弧同一半径上，并沿该点切线旋转（上半圆顺时针可读，下半圆逆时针可读）。
        Box(Modifier.fillMaxSize()) {
            val labelAngle = if (reverseArc) metric.endAngle + 14f else metric.startAngle - 14f
            val rad = Math.toRadians(labelAngle.toDouble())
            val lower = kotlin.math.sin(rad) > 0
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.align(Alignment.Center)
                    .offset(x = radius * kotlin.math.cos(rad).toFloat(),
                        y = radius * kotlin.math.sin(rad).toFloat())
                    .widthIn(max = 40.dp)
                    .graphicsLayer { rotationZ = if (lower) labelAngle - 90f else labelAngle + 90f }
                    .clearAndSetSemantics { contentDescription = description }
            ) {
                Icon(metric.icon, contentDescription = null, tint = color,
                    modifier = Modifier.size(10.dp))
                Text(value, style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = edgeFontSize, lineHeight = edgeLineHeight),
                    color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
            }
        }
    }
}

@Composable
private fun ActiveSetBody(
    structure: WorkoutStructure,
    elapsedSecondsFlow: Flow<Long>,
    heartRateFlow: Flow<Int?>,
    movement: WorkoutMovementItem?,
    set: WorkoutSetItem?,
    onCompleteSet: () -> Unit,
    onSkipMovement: () -> Unit,
    onResume: () -> Unit,
    onRequestFinish: () -> Unit,
    onOpenMovements: () -> Unit,
    scrollState: androidx.compose.foundation.ScrollState,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryActionSize = 48.dp
    val fontScale = LocalDensity.current.fontScale
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            // 小圆屏或大字体时允许纵向滚动，不压缩触控区域。
            .verticalScroll(scrollState)
            .padding(bottom = 8.dp)
    ) {
        val isEmptyPlan = structure.hasReachedEnd && structure.totalSets == 0
        if (isEmptyPlan) {
            Text(
                text = "此计划暂无训练组",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Text(
                text = "可结束训练并查看回顾",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        } else if ((!structure.hasReachedEnd || structure.allSetsCompleted) && movement != null && set != null) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            val badgeSize = if (compact) 24.dp else 28.dp
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.size(badgeSize).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FitnessCenter, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(movement.name,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 14.sp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().height(16.dp * fontScale)
                            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                            .padding(horizontal = 3.dp))
                    if (fontScale <= 1.0f) Text(set.formatTarget(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = with(LocalDensity.current) { 12.dp.toSp() },
                            lineHeight = with(LocalDensity.current) { 14.dp.toSp() }),
                        color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().height(16.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                            .padding(horizontal = 3.dp))
                }
            }
            }
            Spacer(Modifier.height(4.dp))
            WorkoutPrimaryRow(structure, elapsedSecondsFlow, primaryActionSize, onCompleteSet, onResume)
        }

        Spacer(modifier = Modifier.height(2.dp))

        if (isEmptyPlan) {
            val label = if (structure.isPaused) "继续训练" else "结束训练"
            Button(
                onClick = { if (structure.isPaused) onResume() else onRequestFinish() },
                enabled = !structure.isUpdating,
                label = { Text(label, textAlign = TextAlign.Center) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .semantics { contentDescription = label }
            )
        } else if (movement == null || set == null) {
            WorkoutCompleteButton(structure, primaryActionSize, onCompleteSet, onResume)
        }

        if (!isEmptyPlan && (!structure.hasReachedEnd || structure.allSetsCompleted)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                WorkoutSkipButton(structure, onSkipMovement)
                WorkoutHeartRate(heartRateFlow, if (compact) 44.dp else 48.dp)
                WorkoutMovementButton(structure.isUpdating || structure.allSetsCompleted, onOpenMovements)
            }
        }

        if (structure.isPaused && !structure.allSetsCompleted && !structure.hasReachedEnd) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = when {
                    structure.isPaused -> "继续训练"
                    structure.hasReachedEnd && !structure.allSetsCompleted -> "结束训练"
                    else -> "完成训练"
                },
                style = MaterialTheme.typography.bodyExtraSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WorkoutPrimaryRow(
    structure: WorkoutStructure,
    elapsedSecondsFlow: Flow<Long>,
    actionSize: androidx.compose.ui.unit.Dp,
    onComplete: () -> Unit,
    onResume: () -> Unit
) {
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()) {
            WorkoutElapsedTime(elapsedSecondsFlow, Modifier.weight(1f).height(actionSize))
            WorkoutCompleteButton(structure, actionSize, onComplete, onResume)
        }
}

@Composable
private fun WorkoutCompleteButton(
    structure: WorkoutStructure,
    size: androidx.compose.ui.unit.Dp,
    onComplete: () -> Unit,
    onResume: () -> Unit
) {
    FilledIconButton(
        onClick = { if (structure.isPaused) onResume() else onComplete() },
        enabled = !structure.isUpdating && !structure.allSetsCompleted,
        modifier = Modifier.size(size),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Icon(if (structure.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Check,
            contentDescription = if (structure.isPaused) "继续训练" else "完成这一组",
            modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun WorkoutSkipButton(structure: WorkoutStructure, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = !structure.isUpdating && !structure.isPaused &&
            !structure.hasReachedEnd && !structure.allSetsCompleted && structure.currentMovement != null,
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "跳过此动作，保留未完成组")
        }
    }
}

@Composable
private fun WorkoutMovementButton(isUpdating: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick, enabled = !isUpdating, modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.List, contentDescription = "选择其他动作")
        }
    }
}

@Composable
private fun WorkoutElapsedTime(elapsedSecondsFlow: Flow<Long>, modifier: Modifier) {
    val elapsedSeconds by elapsedSecondsFlow.collectAsStateWithLifecycle(initialValue = 0L)
    val elapsed = formatDuration(elapsedSeconds)
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val baseStyle = MaterialTheme.typography.numeralExtraSmall.copy(fontFeatureSettings = "tnum")
    BoxWithConstraints(
        modifier
            .heightIn(min = 40.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        val availableWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val availableHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        // 用等宽模板按长度测量实际字形宽度，超过 1 小时（如 1:00:00 / 12:34:56）时精确缩放不裁切。
        val measureTemplate = remember(elapsed.length) {
            when {
                elapsed.length >= 8 -> "88:88:88"
                elapsed.length >= 7 -> "8:88:88"
                else -> "88:88"
            }
        }
        val fittedFontSize = remember(measureTemplate, availableWidthPx, availableHeightPx, baseStyle) {
            val maxSizeDp = when {
                measureTemplate.length >= 8 -> 18f
                measureTemplate.length >= 7 -> 20f
                else -> 26f
            }
            // 单次基准测量按比例缩放（O(1)），避免首帧循环多次触发 TextMeasurer 布局。
            val refDp = 20f
            val measured = textMeasurer.measure(
                text = measureTemplate,
                style = baseStyle.copy(fontSize = with(density) { refDp.dp.toSp() }),
                maxLines = 1,
                softWrap = false
            )
            val widthRatio = if (measured.size.width > 0) availableWidthPx / measured.size.width else 1f
            val heightRatio = if (measured.size.height > 0) availableHeightPx / measured.size.height else 1f
            val fittedDp = (refDp * minOf(widthRatio, heightRatio) * 0.96f).coerceIn(10f, maxSizeDp)
            with(density) { fittedDp.dp.toSp() }
        }
        Text(
            text = elapsed,
            style = baseStyle.copy(
                fontSize = fittedFontSize,
                lineHeight = fittedFontSize * 1.15f
            ),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.semantics {
                contentDescription = "总训练时间 $elapsed"
            }
        )
    }
}

@Composable
private fun WorkoutHeartRate(heartRateFlow: Flow<Int?>, size: androidx.compose.ui.unit.Dp) {
    val bpm by heartRateFlow.collectAsStateWithLifecycle(initialValue = null)
    val band = heartRateBand(bpm)
    val density = LocalDensity.current
    val bpmText = bpm?.toString() ?: "--"
    val gaugeProgress = rememberUpdatedState(heartRateGaugeProgress(bpm))
    Box(Modifier.size(size)
        .semantics { contentDescription = "心率 ${bpm?.toString() ?: "--"} bpm，${band.label}，固定视觉分段，仪表刻度40到200" },
        contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { gaugeProgress.value ?: 0f },
            modifier = Modifier.fillMaxSize().padding(1.dp).clearAndSetSemantics {},
            startAngle = 135f, endAngle = 45f, strokeWidth = 2.dp,
            colors = ProgressIndicatorDefaults.colors(
                indicatorColor = band.color,
                trackColor = MaterialTheme.colorScheme.outlineVariant
            )
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clearAndSetSemantics {}) {
            Text(bpmText,
                style = MaterialTheme.typography.numeralExtraSmall.copy(
                     fontSize = with(density) {
                         ((size.value - 12f) / (bpmText.length * 0.62f)).coerceAtMost(12f).dp.toSp()
                     },
                     lineHeight = with(density) { 16.dp.toSp() }, fontFeatureSettings = "tnum"),
                color = band.color)
            Text("bpm", style = MaterialTheme.typography.labelSmall.copy(
                fontSize = with(density) { 7.dp.toSp() }, lineHeight = with(density) { 8.dp.toSp() }),
                color = band.color)
            Icon(Icons.Rounded.Favorite, contentDescription = null, tint = band.color,
                modifier = Modifier.size(9.dp))
        }
    }
}

/** 无底色的目标数据：保留数值层级，避免与主操作争夺注意。 */
@Composable
private fun ReadOnlyDataCard(
    value: TargetValue,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        modifier = modifier
            .padding(horizontal = 4.dp)
    ) {
        Text(
            text = value.number,
            style = MaterialTheme.typography.numeralExtraSmall.copy(
                fontSize = 22.sp,
                lineHeight = 26.sp,
                fontFeatureSettings = "tnum"
            ),
            color = if (highlight) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (value.unit.isNotEmpty()) {
            Text(
                text = value.unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
    }
}

/** Dot indicator for the sets of the current movement plus "n / total" and warmup/paused badges. */
@Composable
private fun SetProgressRow(
    movement: WorkoutMovementItem,
    currentSetIndex: Int,
    isWarmup: Boolean,
    isPaused: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isPaused) {
            StatusPill(
                text = "已暂停",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        } else if (isWarmup) {
            StatusPill(
                text = "热身",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }

        if (movement.totalSets in 1..8) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                movement.sets.forEachIndexed { index, item ->
                    val isCurrent = index == currentSetIndex
                    val color = when {
                        isCurrent -> MaterialTheme.colorScheme.onSurface
                        item.done -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    Box(
                        modifier = Modifier
                            .size(if (isCurrent) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                }
            }
        }

        Text(
            text = "${currentSetIndex + 1}/${movement.totalSets} 组",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Weight × reps (or duration) presented as two numeral tiles, or a list for super sets. */
@Composable
private fun SetTargetPanel(set: WorkoutSetItem) {
    if (set.isSuperSetRound) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            set.superSetItems.take(3).forEach { sub ->
                Text(
                    text = sub.formatSummary(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }

    val load = when {
        set.selfWeight -> TargetValue("自重", "", "负重")
        set.weight.isNotBlank() -> TargetValue(set.weight, set.unit, "重量")
        else -> TargetValue("--", "", "重量")
    }
    val effort = when {
        set.reps.isNotBlank() -> TargetValue(set.reps, "次", "次数")
        set.durationSeconds != null && set.durationSeconds > 0 ->
            TargetValue(set.durationSeconds.toString(), "秒", "时长")
        else -> TargetValue("--", "", "次数")
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        TargetTile(value = load, modifier = Modifier.weight(1f))
        Text(
            text = "×",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TargetTile(value = effort, modifier = Modifier.weight(1f))
    }
}

private data class TargetValue(val number: String, val unit: String, val caption: String)

@Composable
private fun TargetTile(value: TargetValue, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 4.dp, vertical = 3.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value.number,
                style = MaterialTheme.typography.numeralExtraSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            if (value.unit.isNotEmpty()) {
                Text(
                    text = value.unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Rest countdown
// ---------------------------------------------------------------------------------------------

@Composable
internal fun RestCountdownView(
    structure: WorkoutStructure,
    restTimerFlow: Flow<RestTimerState>,
    heartRateFlow: Flow<Int?>,
    onAdd15Sec: () -> Unit,
    onSubtract15Sec: () -> Unit,
    onSkipRest: () -> Unit,
    onResume: () -> Unit
) {
    val timer by restTimerFlow.collectAsStateWithLifecycle(initialValue = RestTimerState())
    val bpm by heartRateFlow.collectAsStateWithLifecycle(initialValue = null)
    val animatedProgress by animateFloatAsState(
        targetValue = timer.progress,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "RestProgress"
    )
    // 视觉提前十秒提示；实际震动时机仍由 controller 管理。
    val isUrgent = timer.remainingSeconds in 1..10 && !structure.isPaused
    val indicatorColor by animateColorAsState(
        targetValue = if (isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        label = "RestColor"
    )

    val restStatus = when {
        structure.isPaused -> "已暂停"
        isUrgent -> "准备下一组"
        else -> "组间休息"
    }
    val restStatusStyle = MaterialTheme.typography.arcSmall
    val band = heartRateBand(bpm)
    val remaining = formatRestSeconds(timer.remainingSeconds)
    ScreenScaffold(
        contentPadding = PaddingValues(0.dp),
        timeText = {
            CurvedLayout(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                curvedRow {
                curvedText(
                    text = "$restStatus · ",
                    style = restStatusStyle,
                    color = indicatorColor,
                    maxSweepAngle = 90f,
                    overflow = TextOverflow.Ellipsis
                )
                curvedComposable {
                    Icon(Icons.Rounded.Favorite, contentDescription = "心率，${band.label}，固定视觉分段",
                        tint = band.color, modifier = Modifier.size(12.dp))
                }
                curvedText(
                    text = " ${bpm?.toString() ?: "--"} bpm",
                    style = restStatusStyle,
                    color = band.color,
                    maxSweepAngle = 60f,
                    overflow = TextOverflow.Ellipsis
                )
                }
            }
        }
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            SpectrumCountdownArc(
                progress = { animatedProgress },
                isUrgent = isUrgent,
                modifier = Modifier.fillMaxSize(),
                strokeWidth = 7.dp
            )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                        .align(Alignment.Center).offset(y = (-4).dp)
                ) {
                        FilledTonalIconButton(
                            onClick = onSubtract15Sec,
                            enabled = !structure.isUpdating && !structure.isPaused,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Transparent),
                            modifier = Modifier.size(48.dp)
                                .semantics { contentDescription = "减少15秒休息" }
                        ) {
                            Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Text(if (LocalDensity.current.fontScale > 1.3f) "-15" else "-15s",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), maxLines = 1)
                            }
                        }
                        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            // 固定三列为触控留足48dp，数字只在可用宽度内放大，避免大字号裁切。
                            val fittedSize = with(LocalDensity.current) {
                                val hasUnit = remaining.endsWith("s")
                                val digits = remaining.length - if (hasUnit) 1 else 0
                                // 单位 s 以半号字显示，预留约 0.3 个数字宽度，避免末尾被裁切。
                                (maxWidth.value * 0.94f / (digits * 0.56f + if (hasUnit) 0.3f else 0f))
                                    .coerceAtMost(56f).dp.toSp()
                            }
                            Text(
                                text = restCountdownText(remaining, fittedSize),
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontSize = fittedSize, lineHeight = fittedSize * 1.15f,
                                    fontFeatureSettings = "tnum"),
                                color = indicatorColor, maxLines = 1, softWrap = false,
                                modifier = Modifier.semantics { contentDescription = "剩余休息 $remaining" }
                            )
                        }
                        FilledTonalIconButton(
                            onClick = onAdd15Sec,
                            enabled = !structure.isUpdating && !structure.isPaused,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Transparent),
                            modifier = Modifier.size(48.dp)
                                .semantics { contentDescription = "增加15秒休息" }
                        ) {
                            Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Text(if (LocalDensity.current.fontScale > 1.3f) "+15" else "+15s",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), maxLines = 1)
                            }
                        }
                }
                    FilledIconButton(
                        onClick = if (structure.isPaused) onResume else onSkipRest,
                        enabled = !structure.isUpdating,
                        modifier = Modifier.size(64.dp, 52.dp).align(Alignment.Center)
                            .offset(y = 56.dp)
                    ) {
                        Icon(if (structure.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.SkipNext,
                            contentDescription = if (structure.isPaused) "继续训练" else "跳过休息")
                    }

        }
    }
}

// ---------------------------------------------------------------------------------------------
// Page 1: controls (end / pause / water lock / movements)
// ---------------------------------------------------------------------------------------------

@Composable
private fun WorkoutControlsPage(
    isPaused: Boolean,
    isUpdating: Boolean = false,
    onFinish: () -> Unit,
    onTogglePause: () -> Unit,
    onLock: () -> Unit,
    onOpenMovements: () -> Unit
) {
    ScreenScaffold { contentPadding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ControlButton(
                    icon = Icons.Rounded.Flag,
                    enabled = !isUpdating,
                    label = "结束",
                    onClick = onFinish,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
                ControlButton(
                    icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    enabled = !isUpdating,
                    label = if (isPaused) "继续" else "暂停",
                    onClick = onTogglePause,
                    containerColor = if (isPaused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (isPaused) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ControlButton(
                    icon = Icons.Rounded.WaterDrop,
                    enabled = !isUpdating,
                    label = "防水",
                    onClick = onLock,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                ControlButton(
                    icon = Icons.AutoMirrored.Rounded.List,
                    enabled = !isUpdating,
                    label = "动作",
                    onClick = onOpenMovements,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            }

        }
    }
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = containerColor,
                contentColor = contentColor
            ),
            modifier = Modifier.size(52.dp)
        ) {
            Icon(icon, contentDescription = label)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyExtraSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Water lock: swallows every touch so droplets cannot trigger buttons. Press and hold
 * anywhere for [WATER_LOCK_HOLD_MS] to unlock; short touches (water) never reach the hold limit.
 */
@Composable
private fun WaterLockOverlay(onUnlock: () -> Unit) {
    val holdProgress = remember { Animatable(0f) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        coroutineScope {
                            val holdJob = launch {
                                holdProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(WATER_LOCK_HOLD_MS, easing = LinearEasing)
                                )
                                onUnlock()
                            }
                            tryAwaitRelease()
                            holdJob.cancel()
                            holdProgress.snapTo(0f)
                        }
                    }
                )
            }
    ) {
        CircularProgressIndicator(
            progress = { holdProgress.value },
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            strokeWidth = 5.dp
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.WaterDrop,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "防水锁定",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "按住屏幕解锁",
                style = MaterialTheme.typography.bodyExtraSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private const val WATER_LOCK_HOLD_MS = 1500

// ---------------------------------------------------------------------------------------------
// Ambient & movement picker
// ---------------------------------------------------------------------------------------------

/**
 * Low-power Always-On Display (Ambient Mode) view: pure black OLED background,
 * no solid fills, subtle pixel shift for burn-in protection.
 *
 * 环境模式下只订阅「分钟」粒度的时间流，避免 AOD 每秒刷新（耗电 + 环境屏发涩）。
 * 组间休息最后 5 秒的逐秒震动与归零提醒由 controller 的 ticker 独立驱动，不依赖这里的 UI。
 */
@Composable
private fun AmbientWorkoutView(
    structure: WorkoutStructure,
    elapsedMinutes: Flow<Long>,
    restTimerFlow: Flow<RestTimerState>,
    heartRateFlow: Flow<Int?>,
    burnInOffsetDp: Int
) {
    val elapsedMin by elapsedMinutes.collectAsStateWithLifecycle(initialValue = 0L)
    val restTimer by restTimerFlow.collectAsStateWithLifecycle(initialValue = RestTimerState())

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .offset(x = burnInOffsetDp.dp, y = burnInOffsetDp.dp),
        contentAlignment = Alignment.Center
    ) {
        if (structure.isResting) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (structure.isPaused) "已暂停" else "组间休息",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.LightGray
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (restTimer.remainingSeconds <= 0) "即将开始" else formatRestSeconds(restTimer.remainingSeconds),
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                    color = Color.White
                )
                AmbientHeartRate(heartRateFlow = heartRateFlow)
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 20.dp)
            ) {
                Text(
                    text = if (structure.isPaused) "已暂停" else "$elapsedMin 分钟",
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = Color.LightGray
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = structure.currentMovement?.name ?: "训练中",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                structure.currentMovement?.let { move ->
                    Text(
                        text = "第 ${structure.currentSetIndex + 1} / ${move.totalSets} 组",
                        style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                        color = Color.White
                    )
                }
                structure.currentSet?.takeIf { !it.isSuperSetRound }?.let { set ->
                    Text(
                        text = set.formatTarget(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.LightGray
                    )
                }
                AmbientHeartRate(heartRateFlow = heartRateFlow)
            }
        }
    }
}

/** 环境模式下的心率叶子节点：只有这行文字会随心率刷新。 */
@Composable
private fun AmbientHeartRate(heartRateFlow: Flow<Int?>) {
    // 首次立即显示，之后每分钟取最新值；离开环境模式或停止界面时一并取消。
    val ambientHeartRate = remember(heartRateFlow) {
        flow {
            heartRateFlow.conflate().collect {
                emit(it)
                delay(60_000)
            }
        }
    }
    val hr by ambientHeartRate.collectAsStateWithLifecycle(initialValue = null)
    if (hr == null) return
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = "$hr BPM",
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = Color.LightGray
    )
}

@Composable
internal fun MovementPickerOverlay(
    structure: WorkoutStructure,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val movements = structure.session?.movements.orEmpty()

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(onClick = onClose) {
                Text("返回")
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("切换动作")
                }
            }
            itemsIndexed(movements, key = { idx, item -> "${idx}_${item.name}" }) { idx, movement ->
                val isCurrent = idx == structure.currentMovementIndex
                Button(
                    onClick = { onSelect(idx) },
                    enabled = !structure.isUpdating,
                    colors = if (isCurrent) {
                        ButtonDefaults.buttonColors()
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    },
                    label = {
                        Text(
                            text = movement.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text("${movement.completedSets} / ${movement.totalSets} 组")
                    },
                    icon = if (movement.isAllDone) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else null,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .transformedHeight(this, transformationSpec)
                        .fillMaxWidth()
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Heart-rate zones & formatting helpers
// ---------------------------------------------------------------------------------------------

private val HEART_ZONE_LABELS = listOf("热身", "燃脂", "有氧", "无氧", "极限")

/** Max heart rate is not available from the watch profile here, so a generic estimate is used. */
private const val ESTIMATED_MAX_HEART_RATE = 190

private fun heartZoneIndex(bpm: Int?): Int? {
    if (bpm == null || bpm <= 0) return null
    val ratio = bpm.toFloat() / ESTIMATED_MAX_HEART_RATE
    return when {
        ratio < 0.6f -> 0
        ratio < 0.7f -> 1
        ratio < 0.8f -> 2
        ratio < 0.9f -> 3
        else -> 4
    }
}

@Composable
private fun zoneColor(zone: Int): Color = when (zone) {
    0 -> MaterialTheme.colorScheme.secondary
    1 -> MaterialTheme.colorScheme.primary
    2 -> MaterialTheme.colorScheme.primary
    3 -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.error
}

internal fun formatDuration(totalSeconds: Long): String {
    val total = totalSeconds.coerceAtLeast(0L)
    val secs = total % 60
    val totalMins = total / 60
    val hours = totalMins / 60
    val mins = totalMins % 60
    // 手写补零：这些函数每秒被调用多次，`String.format` 的 Formatter/Locale 开销不划算。
    return buildString {
        if (hours > 0) {
            append(hours)
            append(':')
            appendPadded(mins)
        } else {
            appendPadded(totalMins)
        }
        append(':')
        appendPadded(secs)
    }
}

internal fun formatRestSeconds(seconds: Int): String {
    val total = seconds.coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return if (m > 0) {
        buildString {
            append(m)
            append(':')
            appendPadded(s.toLong())
        }
    } else {
        "${s}s"
    }
}

private fun StringBuilder.appendPadded(value: Long) {
    if (value < 10) append('0')
    append(value)
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

private fun previewStructure(isPaused: Boolean = false): WorkoutStructure {
    val bench = WorkoutMovementItem(
        name = "平板杠铃卧推",
        sets = List(4) { WorkoutSetItem(it, weight = "82.5", unit = "kg", reps = "8", done = it < 1) }
    )
    val session = WorkoutSession(
        sessionId = "preview",
        planId = "plan",
        sourceType = PlanSourceType.TODAY_TRAIN,
        title = "胸肩三头强化",
        dateStr = "2026-12-10",
        startTimeMillis = 0L,
        movements = listOf(bench),
        clientRequestId = "req"
    )
    return WorkoutStructure(
        session = session,
        currentMovementIndex = 0,
        currentSetIndex = 1,
        isPaused = isPaused,
        isResting = false,
        completedSets = 1,
        totalSets = 4
    )
}

@WearPreviewDevices
@Composable
private fun WorkoutActivePreview() {
    XunjiWearTheme {
        ActiveSetView(
            structure = previewStructure(),
            elapsedSecondsFlow = flowOf(754L),
            heartRateFlow = flowOf<Int?>(134),
            onCompleteSet = {},
            onSkipMovement = {},
            onResume = {},
            onRequestFinish = {}, onOpenMovements = {}
        )
    }
}

@WearPreviewDevices
@Composable
private fun WorkoutRestPreview() {
    XunjiWearTheme {
        RestCountdownView(
            structure = previewStructure().copy(isResting = true),
            restTimerFlow = flowOf(
                RestTimerState(
                    isRunning = true,
                    totalSeconds = 90,
                    remainingSeconds = 37
                )
            ),
            heartRateFlow = flowOf<Int?>(128),
            onAdd15Sec = {},
            onSubtract15Sec = {},
            onSkipRest = {},
            onResume = {}
        )
    }
}

@WearPreviewDevices
@Composable
private fun WorkoutControlsPreview() {
    XunjiWearTheme {
        WorkoutControlsPage(
            isPaused = false,
            onFinish = {},
            onTogglePause = {},
            onLock = {},
            onOpenMovements = {}
        )
    }
}

@WearPreviewDevices
@Composable
private fun WaterLockPreview() {
    XunjiWearTheme {
        WaterLockOverlay(onUnlock = {})
    }
}









/** 休息倒计时：单位 s 缩小为半号字，保证 58s / 120s 等不被裁切。 */
internal fun restCountdownText(remaining: String, fontSize: androidx.compose.ui.unit.TextUnit) =
    androidx.compose.ui.text.buildAnnotatedString {
        if (remaining.endsWith("s")) {
            append(remaining.dropLast(1))
            pushStyle(androidx.compose.ui.text.SpanStyle(fontSize = fontSize * 0.5f))
            append("s")
            pop()
        } else append(remaining)
    }

/** 原型里的确认键：沿屏幕边缘倾斜的胶囊，而非圆形按钮。 */
private val TiltedPillShape = object : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density
    ): androidx.compose.ui.graphics.Outline {
        val w = with(density) { 62.dp.toPx() }
        val h = with(density) { 44.dp.toPx() }
        val left = (size.width - w) / 2f
        val top = (size.height - h) / 2f
        val path = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(
                left, top, left + w, top + h,
                androidx.compose.ui.geometry.CornerRadius(h / 2f)))
        }
        val m = androidx.compose.ui.graphics.Matrix().apply {
            translate(size.width / 2f, size.height / 2f)
            rotateZ(-30f)
            translate(-size.width / 2f, -size.height / 2f)
        }
        path.transform(m)
        return androidx.compose.ui.graphics.Outline.Generic(path)
    }
}
