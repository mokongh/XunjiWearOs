package com.xunji.wear.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.LinearProgressIndicatorDefaults
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.xunji.wear.R
import com.xunji.wear.core.security.ApiKeyStore
import com.xunji.wear.core.security.UserPreferences
import com.xunji.wear.core.theme.HealthMetricTile
import com.xunji.wear.core.theme.PulsingHeartIcon
import com.xunji.wear.core.theme.StatusPill
import com.xunji.wear.core.theme.TonalIconBadge
import com.xunji.wear.core.theme.XunjiWearTheme
import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutPlan
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.data.model.WorkoutSetItem
import com.xunji.wear.data.repository.XunjiRepository
import com.xunji.wear.service.WorkoutSessionController
import com.xunji.wear.service.WorkoutStructure
import com.xunji.wear.ui.workout.formatDuration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

@Composable
fun HomeScreen(
    repository: XunjiRepository,
    apiKeyStore: ApiKeyStore,
    workoutController: WorkoutSessionController,
    onSelectPlan: (String) -> Unit,
    onResumeActiveWorkout: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val plans by repository.allPlansFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val prefs by apiKeyStore.preferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())
    // 只订阅「结构」：秒数与心率走独立 Flow，首页不会每秒整体重组
    val structure by workoutController.structure.collectAsStateWithLifecycle(initialValue = WorkoutStructure())

    var isRefreshing by remember { mutableStateOf(false) }
    var syncErrorMessage by remember { mutableStateOf<String?>(null) }
    var resumeTick by remember { mutableIntStateOf(0) }

    // 每次回到前台（包含热启动、从表盘/磁贴切回）都触发一次限频同步，避免长期驻留内存不拉取新模版。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        resumeTick += 1
    }

    // Automatically sync in background whenever keys are available or app resumes (rate-limited inside repository)
    LaunchedEffect(prefs.trainApiKey, prefs.templateApiKey, resumeTick) {
        if (prefs.hasAnyApiKey) {
            isRefreshing = true
            val outcome = repository.refreshPlans(force = false)
            syncErrorMessage = outcome.message
            isRefreshing = false
        }
    }

    HomeScreenContent(
        plans = plans,
        hasAnyApiKey = prefs.hasAnyApiKey,
        activeSession = structure.session,
        activeCompletedSets = structure.completedSets,
        activeTotalSets = structure.totalSets,
        elapsedSecondsFlow = workoutController.elapsedSeconds,
        heartRateFlow = workoutController.heartRate,
        isRefreshing = isRefreshing,
        syncErrorMessage = syncErrorMessage,
        onSelectPlan = onSelectPlan,
        onResumeActiveWorkout = onResumeActiveWorkout,
        onOpenSettings = onOpenSettings
    )
}

@Composable
internal fun HomeScreenContent(
    plans: List<WorkoutPlan>,
    hasAnyApiKey: Boolean,
    activeSession: WorkoutSession?,
    activeCompletedSets: Int,
    activeTotalSets: Int,
    elapsedSecondsFlow: Flow<Long>,
    heartRateFlow: Flow<Int?>,
    isRefreshing: Boolean,
    syncErrorMessage: String?,
    onSelectPlan: (String) -> Unit,
    onResumeActiveWorkout: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    val todayPlans = remember(plans) { plans.filter { it.sourceType == PlanSourceType.TODAY_TRAIN } }
    val templatePlans = remember(plans) { plans.filter { it.sourceType == PlanSourceType.AGENT_TEMPLATE } }

    Box(modifier = Modifier.fillMaxSize()) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.scrollable(
                        state = listState,
                        orientation = Orientation.Vertical,
                        reverseDirection = true,
                        overscrollEffect = rememberOverscrollEffect()
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("设置")
                    }
                }
            }
        ) { contentPadding ->
            TransformingLazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize()
            ) {
                // 应用标志与标题居中显示。
                item(key = "brand_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_stat_xunji),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Text(
                            text = "训记",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                // Active workout hero card when a session is in progress
                val currentSession = activeSession
                if (currentSession != null) {
                    item(key = "active_workout_banner") {
                        ActiveWorkoutHeroCard(
                            session = currentSession,
                            completedSets = activeCompletedSets,
                            totalSets = activeTotalSets,
                            elapsedSecondsFlow = elapsedSecondsFlow,
                            heartRateFlow = heartRateFlow,
                            transformationSpec = transformationSpec,
                            onClick = onResumeActiveWorkout
                        )
                    }
                }

                // Section 1: Today's created trains
                item(key = "header_today") {
                    ListSubHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(
                                ListHeaderDefaults.minimumTopListContentPadding,
                                ListHeaderDefaults.minimumBottomListContentPadding
                            ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.FitnessCenter,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("今日训练") }
                    )
                }

                if (todayPlans.isEmpty()) {
                    item(key = "empty_today") {
                        EmptySectionCard(
                            icon = Icons.Rounded.EventAvailable,
                            message = if (isRefreshing) "正在自动同步今日训练…" else (if (syncErrorMessage != null) "今日训练同步失败" else "暂未获取到今日训练"),
                            transformationSpec = transformationSpec
                        )
                    }
                } else {
                    items(items = todayPlans, key = { it.id }) { plan ->
                        WorkoutPlanCard(
                            plan = plan,
                            icon = Icons.Rounded.FitnessCenter,
                            badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            accentColor = MaterialTheme.colorScheme.primary,
                            transformationSpec = transformationSpec,
                            onClick = { onSelectPlan(plan.id) }
                        )
                    }
                }

                if (plans.isNotEmpty()) {
                    item(key = "overview_strip") {
                        val todayTotalSets = remember(todayPlans) { todayPlans.sumOf { it.totalSets } }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            HealthMetricTile(
                                icon = Icons.Rounded.FitnessCenter,
                                label = "今日组数",
                                value = "$todayTotalSets 组",
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            HealthMetricTile(
                                icon = Icons.Rounded.FolderSpecial,
                                label = "模板库",
                                value = "${templatePlans.size} 个",
                                accentColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Section 2: Agent Templates folder
                item(key = "header_templates") {
                    ListSubHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(
                                ListHeaderDefaults.minimumTopListContentPadding,
                                ListHeaderDefaults.minimumBottomListContentPadding
                            ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("模板库") }
                    )
                }

                if (templatePlans.isEmpty()) {
                    item(key = "empty_templates") {
                        EmptySectionCard(
                            icon = Icons.Rounded.FolderSpecial,
                            message = if (isRefreshing) "正在自动同步模板…" else "暂无模板",
                            transformationSpec = transformationSpec
                        )
                    }
                } else {
                    items(items = templatePlans, key = { it.id }) { plan ->
                        WorkoutPlanCard(
                            plan = plan,
                            icon = Icons.Rounded.FolderSpecial,
                            badgeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            badgeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            transformationSpec = transformationSpec,
                            onClick = { onSelectPlan(plan.id) }
                        )
                    }
                }

                // Gentle setup prompt when no API keys are configured
                if (!hasAnyApiKey) {
                    item(key = "missing_keys_footer") {
                        TitleCard(
                            onClick = onOpenSettings,
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Key,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text("配置训记 Key")
                                }
                            },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                titleColor = MaterialTheme.colorScheme.onTertiaryContainer
                            ),
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .transformedHeight(this, transformationSpec)
                                .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)
                                .fillMaxWidth()
                        ) {
                            Text(
                                text = "在 设置 → 训记接口配置 中填入 Key 后自动同步",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                // Subtle error notice at bottom if background sync encountered an issue
                syncErrorMessage?.let { errorMsg ->
                    item(key = "sync_error_footer") {
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodyExtraSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // 同步状态交给列表刷新本身表达，避免整屏描边盖住内容
    }
}

@Composable
private fun TransformingLazyColumnItemScope.ActiveWorkoutHeroCard(
    session: WorkoutSession,
    completedSets: Int,
    totalSets: Int,
    elapsedSecondsFlow: Flow<Long>,
    heartRateFlow: Flow<Int?>,
    transformationSpec: TransformationSpec,
    onClick: () -> Unit
) {
    val progress = if (totalSets > 0) {
        (completedSets.toFloat() / totalSets.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        transformation = SurfaceTransformation(transformationSpec),
        modifier = Modifier
            .transformedHeight(this, transformationSpec)
            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)
            .fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier.size(36.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                    strokeWidth = 3.dp,
                    colors = ProgressIndicatorDefaults.colors(
                        indicatorColor = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f)
                    )
                )
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "继续训练",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(
                        text = "训练中",
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                    ActiveElapsedText(
                        elapsedSecondsFlow = elapsedSecondsFlow,
                        style = MaterialTheme.typography.numeralExtraSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = session.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "$completedSets/$totalSets 组",
                        style = MaterialTheme.typography.bodyExtraSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                    ActiveHeartRateRow(
                        heartRateFlow = heartRateFlow,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveElapsedText(
    elapsedSecondsFlow: Flow<Long>,
    style: TextStyle,
    color: Color
) {
    val seconds by elapsedSecondsFlow.collectAsStateWithLifecycle(initialValue = 0L)
    Text(
        text = formatDuration(seconds),
        style = style,
        color = color
    )
}

@Composable
private fun ActiveHeartRateRow(
    heartRateFlow: Flow<Int?>,
    tint: Color
) {
    val bpm by heartRateFlow.collectAsStateWithLifecycle(initialValue = null)
    if (bpm == null) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        PulsingHeartIcon(bpm = bpm, size = 11.dp, tint = tint)
        Spacer(modifier = Modifier.width(2.dp))
        Text(
            text = "$bpm",
            style = MaterialTheme.typography.bodyExtraSmall,
            color = tint
        )
    }
}

@Composable
private fun TransformingLazyColumnItemScope.WorkoutPlanCard(
    plan: WorkoutPlan,
    icon: ImageVector,
    badgeContainerColor: Color,
    badgeContentColor: Color,
    accentColor: Color,
    transformationSpec: TransformationSpec,
    onClick: () -> Unit
) {
    val progress = if (plan.totalSets > 0) {
        (plan.completedSets.toFloat() / plan.totalSets.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val sourceLabel = if (plan.sourceType == PlanSourceType.TODAY_TRAIN) "今日训练" else "模板"

    Card(
        onClick = onClick,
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
        Column(modifier = Modifier.fillMaxWidth()) {
            // 第一行：来源胶囊 + 左右进度
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(badgeContainerColor)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeContentColor,
                        maxLines = 1
                    )
                }
                Text(
                    text = "${plan.completedSets}/${plan.totalSets} 组",
                    style = MaterialTheme.typography.bodyExtraSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = plan.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        overflow = TextOverflow.Visible
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${plan.totalMovements} 动作 · ${plan.totalSets} 组",
                        style = MaterialTheme.typography.bodyExtraSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (plan.completedSets > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    strokeWidth = LinearProgressIndicatorDefaults.StrokeWidthSmall,
                    colors = ProgressIndicatorDefaults.colors(
                        indicatorColor = accentColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                )
            }
        }
    }
}

@Composable
internal fun TransformingLazyColumnItemScope.EmptySectionCard(
    icon: ImageVector,
    message: String,
    transformationSpec: TransformationSpec
) {
    Card(
        onClick = {},
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        transformation = SurfaceTransformation(transformationSpec),
        modifier = Modifier
            .transformedHeight(this, transformationSpec)
            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)
            .fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun HomeScreenPreview() {
    XunjiWearTheme {
        val samplePlans = listOf(
            WorkoutPlan(
                id = "today_1",
                sourceType = PlanSourceType.TODAY_TRAIN,
                title = "胸肩三头强化",
                dateStr = "2026-12-09",
                movements = listOf(
                    WorkoutMovementItem(
                        name = "平板杠铃卧推",
                        sets = List(4) { WorkoutSetItem(it, weight = "80", reps = "8", done = it < 2) }
                    ),
                    WorkoutMovementItem(
                        name = "上斜哑铃推举",
                        sets = List(4) { WorkoutSetItem(it, weight = "28", reps = "10") }
                    )
                )
            ),
            WorkoutPlan(
                id = "tpl_1",
                sourceType = PlanSourceType.AGENT_TEMPLATE,
                title = "PPL 拉力日模版",
                dateStr = "2026-12-09",
                movements = listOf(
                    WorkoutMovementItem(
                        name = "引体向上",
                        sets = List(4) { WorkoutSetItem(it, selfWeight = true, reps = "10") }
                    )
                )
            )
        )
        HomeScreenContent(
            plans = samplePlans,
            hasAnyApiKey = true,
            activeSession = WorkoutSession(
                sessionId = "preview",
                planId = "today_1",
                sourceType = PlanSourceType.TODAY_TRAIN,
                title = "胸肩三头强化",
                dateStr = "2026-12-09",
                startTimeMillis = 0L,
                movements = samplePlans.first().movements,
                clientRequestId = "preview"
            ),
            activeCompletedSets = 3,
            activeTotalSets = 12,
            elapsedSecondsFlow = flowOf(754L),
            heartRateFlow = flowOf<Int?>(134),
            isRefreshing = false,
            syncErrorMessage = null,
            onSelectPlan = {},
            onResumeActiveWorkout = {},
            onOpenSettings = {}
        )
    }
}



