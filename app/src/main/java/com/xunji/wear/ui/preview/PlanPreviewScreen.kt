package com.xunji.wear.ui.preview

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.xunji.wear.core.theme.StatusPill
import com.xunji.wear.core.theme.XunjiWearTheme
import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutPlan
import com.xunji.wear.data.model.WorkoutSetItem
import com.xunji.wear.data.repository.XunjiRepository
import com.xunji.wear.service.WorkoutSessionController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.coroutines.coroutineContext

@Composable
fun PlanPreviewScreen(
    planId: String,
    repository: XunjiRepository,
    workoutController: WorkoutSessionController,
    onWorkoutStarted: (WorkoutPlan) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMovements: () -> Unit,
    isAmbient: Boolean = false
) {
    var plan by remember(planId) { mutableStateOf<WorkoutPlan?>(null) }

    LaunchedEffect(planId) {
        plan = repository.getPlanById(planId)
    }

    PlanPreviewStartContent(
        plan = plan,
        onStartWorkout = workoutController::startWorkout,
        onWorkoutStarted = {
            plan?.let(onWorkoutStarted)
        },
        onOpenSettings = onOpenSettings,
        onOpenMovements = onOpenMovements,
        isAmbient = isAmbient
    )
}

@Composable
internal fun PlanPreviewStartContent(
    plan: WorkoutPlan?,
    onStartWorkout: suspend (WorkoutPlan) -> Unit,
    onWorkoutStarted: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMovements: () -> Unit,
    isAmbient: Boolean = false
) {
    val planId = plan?.id
    val context = LocalContext.current
    var isStarting by remember(planId) { mutableStateOf(false) }
    var isRequestingPermissions by remember(planId) { mutableStateOf(false) }
    var startError by remember(planId) { mutableStateOf<String?>(null) }
    // 提交后的短暂反馈不能被返回手势打断；权限等待期间仍可正常返回。
    BackHandler(enabled = isStarting) {}
    val startAction: () -> Unit = {
        if (plan != null && !isStarting) {
            isStarting = true
            startError = null
        }
    }

    LaunchedEffect(planId, isStarting) {
        if (!isStarting) return@LaunchedEffect
        val currentPlan = plan ?: return@LaunchedEffect
        try {
            val startedAt = SystemClock.uptimeMillis()
            onStartWorkout(currentPlan)
            // 先提交，再确保加载态实际经过绘制；慢启动不额外等待。
            withFrameNanos {}
            withFrameNanos {}
            if ((coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) > 0f && !isAmbient) {
                delay((400L - (SystemClock.uptimeMillis() - startedAt)).coerceAtLeast(0L))
            }
            onWorkoutStarted()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            startError = if (error is SecurityException) {
                "训练所需权限未就绪，请检查权限后重试"
            } else {
                "训练暂时无法开始，请重试"
            }
            isStarting = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        // 拒绝传感器权限仍可训练；只有本页发起的请求才能触发开始。
        if (isRequestingPermissions) {
            isRequestingPermissions = false
            startAction()
        }
    }

    PlanPreviewContent(
        plan = plan,
        isStarting = isStarting,
        isRequestingPermissions = isRequestingPermissions,
        startError = startError,
        isAmbient = isAmbient,
        onStartClick = {
            if (plan != null && !isStarting && !isRequestingPermissions) {
                val missingPermissions = arrayOf(
                    "android.permission.health.READ_HEART_RATE",
                    Manifest.permission.ACTIVITY_RECOGNITION,
                    Manifest.permission.POST_NOTIFICATIONS
                ).filter {
                    ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missingPermissions.isEmpty()) {
                    startAction()
                } else {
                    isRequestingPermissions = true
                    permissionLauncher.launch(missingPermissions.toTypedArray())
                }
            }
        },
        onOpenSettings = onOpenSettings,
        onOpenMovements = onOpenMovements
    )
}

/**
 * Google 锻炼 App 风格的「开始训练」页：
 * 中央大圆开始键，左侧设置、右侧当前计划动作，下方是计划名。
 */
@Composable
internal fun PlanPreviewContent(
    plan: WorkoutPlan?,
    isStarting: Boolean,
    onStartClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMovements: () -> Unit,
    isRequestingPermissions: Boolean = false,
    startError: String? = null,
    isAmbient: Boolean = false
) {
    val scrollState = rememberScrollState()
    val statusSlotHeight = 24.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)

    ScreenScaffold(scrollState = scrollState, scrollIndicator = null) { contentPadding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(contentPadding)) {
        val ringSize = (maxWidth - 104.dp).coerceIn(68.dp, 88.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState, enabled = scrollState.maxValue > 0)
                        .heightIn(min = maxHeight)
                ) {
                    if (startError == null) {
                    // 与底部状态槽对称，让按钮与计划名整体居中，状态切换不重排。
                    Spacer(modifier = Modifier.height(statusSlotHeight))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        RoundActionButton(
                            icon = Icons.Rounded.Settings,
                            label = "设置",
                            onClick = onOpenSettings,
                            enabled = !isStarting && !isRequestingPermissions
                        )
                        Box(
                             modifier = Modifier.size(ringSize),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = isStarting,
                                transitionSpec = {
                                    (fadeIn(tween(160)) + scaleIn(tween(200, easing = FastOutSlowInEasing), initialScale = 0.85f))
                                        .togetherWith(fadeOut(tween(120)) + scaleOut(tween(150), targetScale = 0.85f))
                                },
                                label = "StartButtonToIndicator"
                            ) { starting ->
                                if (starting) {
                                    StartingIndicator(
                                        modifier = Modifier.size(48.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        animated = !isAmbient
                                    )
                                } else {
                                    StartWorkoutButton(
                                        isRequestingPermissions = isRequestingPermissions,
                                        diameter = (ringSize * 124f / 180f).coerceIn(48.dp, 60.dp),
                                        enabled = plan != null && !isStarting && !isRequestingPermissions,
                                        onClick = onStartClick
                                    )
                                }
                            }
                        }
                        RoundActionButton(
                            icon = Icons.Rounded.FormatListNumbered,
                            label = "当前计划动作",
                            onClick = onOpenMovements,
                            enabled = plan != null && !isStarting && !isRequestingPermissions
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = plan?.title ?: "加载计划中…",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )

                    Box(
                        modifier = Modifier.height(statusSlotHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isStarting || isRequestingPermissions) StatusPill(
                            text = if (isStarting) "正在开始训练…" else "等待权限确认…",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    } else {
                        Text(
                            text = plan?.title.orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Card(
                            onClick = onStartClick,
                            enabled = plan != null && !isStarting && !isRequestingPermissions,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                                .semantics { contentDescription = "重试开始训练" }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("未能开始训练", style = MaterialTheme.typography.titleSmall)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(startError, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("点按重试", style = MaterialTheme.typography.labelMedium)
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun StartWorkoutButton(
    isRequestingPermissions: Boolean,
    diameter: Dp,
    enabled: Boolean,
    onClick: () -> Unit
) {
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = if (isRequestingPermissions) MaterialTheme.colorScheme.primary else Color.Unspecified,
            disabledContentColor = if (isRequestingPermissions) MaterialTheme.colorScheme.onPrimary else Color.Unspecified
        ),
        shapes = IconButtonDefaults.shapes(CircleShape),
        modifier = Modifier.size(diameter)
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = "开始训练",
            modifier = Modifier.size(30.dp)
        )
    }
}

@Composable
private fun RoundActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun TransformingLazyColumnItemScope.MovementRow(
    index: Int,
    movement: WorkoutMovementItem,
    transformationSpec: TransformationSpec
) {
    val firstSet = movement.sets.firstOrNull()
    val target = firstSet?.formatTarget().orEmpty()
    val restInfo = movement.restTimeSeconds?.takeIf { it > 0 }?.let { " · 休${it}s" }.orEmpty()
    val subtitle = "${movement.totalSets} 组" +
        if (target.isNotBlank()) " · $target$restInfo" else ""

    Card(
        onClick = {},
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        transformation = SurfaceTransformation(transformationSpec),
        modifier = Modifier
            .transformedHeight(this, transformationSpec)
            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)
            .fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            // Numbered tonal index pill
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.numeralExtraSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = movement.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyExtraSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}

@WearPreviewDevices
@Composable
private fun PlanPreviewScreenPreview() {
    XunjiWearTheme {
        PlanPreviewContent(
            plan = WorkoutPlan(
                id = "today_1",
                sourceType = PlanSourceType.TODAY_TRAIN,
                title = "胸肩三头强化",
                dateStr = "2026-12-09",
                movements = listOf(
                    WorkoutMovementItem(
                        name = "平板杠铃卧推",
                        restTimeSeconds = 120,
                        sets = List(4) { WorkoutSetItem(it, weight = "80", reps = "8") }
                    ),
                    WorkoutMovementItem(
                        name = "上斜哑铃推举",
                        restTimeSeconds = 90,
                        sets = List(4) { WorkoutSetItem(it, weight = "28", reps = "10") }
                    ),
                    WorkoutMovementItem(
                        name = "绳索夹胸",
                        restTimeSeconds = 60,
                        sets = List(3) { WorkoutSetItem(it, weight = "20", reps = "15") }
                    )
                )
            ),
            isStarting = false,
            onStartClick = {},
            onOpenSettings = {},
            onOpenMovements = {}
        )
    }
}




