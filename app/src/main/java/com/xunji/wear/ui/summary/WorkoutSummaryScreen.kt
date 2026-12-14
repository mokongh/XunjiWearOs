package com.xunji.wear.ui.summary

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.xunji.wear.core.security.ApiKeyStore
import com.xunji.wear.core.security.UserPreferences
import com.xunji.wear.core.theme.HealthMetricTile
import com.xunji.wear.data.model.SyncStatus
import com.xunji.wear.data.repository.XunjiRepository
import com.xunji.wear.ui.workout.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WorkoutSummaryScreen(
    sessionId: String,
    repository: XunjiRepository,
    apiKeyStore: ApiKeyStore,
    isAmbient: Boolean,
    onDone: () -> Unit
) {
    val session by repository.observeSession(sessionId).collectAsStateWithLifecycle(initialValue = null)
    val prefs by apiKeyStore.preferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    Box(modifier = Modifier.fillMaxSize()) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = onDone,
                    modifier = Modifier.scrollable(
                        state = listState,
                        orientation = Orientation.Vertical,
                        reverseDirection = true,
                        overscrollEffect = rememberOverscrollEffect()
                    )
                ) {
                    Text("完成")
                }
            }
        ) { contentPadding ->
            TransformingLazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    // 直接在回顾页顶部播放参考动效：波浪徽章先放大出现 -> 向内收缩蓄力 -> 弹开并浮现奖杯与装饰色块，同时可随时下划查看数据。
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 4.dp)
                    ) {
                        TrophyBadge(
                            modifier = Modifier.size(96.dp),
                            animated = !isAmbient
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (prefs.nickname.isBlank()) {
                                "好样的！"
                            } else {
                                "${prefs.nickname}好样的！"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "查看锻炼回顾",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                val current = session
                if (current != null) {
                    item {
                        Row(
                            modifier = Modifier
                                .transformedHeight(this, transformationSpec)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HealthMetricTile(
                                icon = Icons.Rounded.Timer,
                                label = "总时长",
                                value = formatDuration(current.durationSeconds),
                                modifier = Modifier.weight(1f)
                            )
                            HealthMetricTile(
                                icon = Icons.Rounded.FitnessCenter,
                                label = "完成组数",
                                value = "${current.completedSets}/${current.totalSets}",
                                accentColor = scheme.tertiary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    item {
                        val avgHr = current.healthSummary.avgHeartRateBpm?.let { "$it" } ?: "--"
                        val maxHr = current.healthSummary.maxHeartRateBpm?.let { "$it" } ?: "--"
                        Row(
                            modifier = Modifier
                                .transformedHeight(this, transformationSpec)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HealthMetricTile(
                                icon = Icons.Rounded.Favorite,
                                label = "平均心率",
                                value = avgHr,
                                accentColor = scheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            HealthMetricTile(
                                icon = Icons.Rounded.Favorite,
                                label = "最高心率",
                                value = maxHr,
                                accentColor = scheme.error,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    item {
                        val kcal = current.healthSummary.totalCaloriesKcal?.let { "$it" } ?: "--"
                        HealthMetricTile(
                            icon = Icons.Rounded.LocalFireDepartment,
                            label = "预估消耗（千卡，仅本地）",
                            value = kcal,
                            accentColor = scheme.tertiary,
                            modifier = Modifier
                                .transformedHeight(this, transformationSpec)
                                .fillMaxWidth()
                        )
                    }

                    item {
                        val syncIcon = when (current.syncStatus) {
                            SyncStatus.SYNCED -> Icons.Rounded.CloudDone
                            SyncStatus.LOCAL_ONLY -> Icons.Rounded.CheckCircle
                            else -> Icons.Rounded.CloudSync
                        }
                        val canRetry = current.syncStatus == SyncStatus.PENDING_SYNC ||
                            current.syncStatus == SyncStatus.SYNC_FAILED
                        FilledTonalButton(
                            onClick = {
                                if (canRetry) repository.enqueueSyncWork(current.sessionId)
                            },
                            enabled = canRetry,
                            label = {
                                Text(
                                    when (current.syncStatus) {
                                        SyncStatus.SYNCED -> "已同步至训记"
                                        SyncStatus.SYNCING -> "正在同步到训记…"
                                        SyncStatus.PENDING_SYNC -> "待同步（点击重试）"
                                        SyncStatus.SYNC_FAILED -> "同步失败（点击重试）"
                                        SyncStatus.LOCAL_ONLY -> "已保存在手表本地"
                                    }
                                )
                            },
                            secondaryLabel = current.syncMessage?.let { msg -> { Text(msg) } },
                            icon = {
                                Icon(
                                    syncIcon,
                                    contentDescription = null,
                                    tint = if (current.syncStatus == SyncStatus.SYNCED) {
                                        scheme.secondary
                                    } else {
                                        scheme.primary
                                    }
                                )
                            },
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .transformedHeight(this, transformationSpec)
                                .fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

/**
 * 参考 Wear OS 锻炼回顾的奖杯徽章动效：
 * 1. 波浪花瓣徽章先以饱满尺寸呈现并缓缓旋转；
 * 2. 向内收缩蓄力（anticipation）；
 * 3. 弹性回弹展开，同时浮现正向奖杯图标、深灰背景有机色块、半透明重叠色块与点缀圆点；
 * 4. 花瓣底座继续舒缓旋转并自然停稳，奖杯始终保持端正清晰。
 */
@Composable
internal fun TrophyBadge(modifier: Modifier = Modifier, animated: Boolean = true) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val lobeTint = lerp(primary, secondary, 0.55f)
    val pebble = MaterialTheme.colorScheme.onSurfaceVariant
    val trophyTint = MaterialTheme.colorScheme.onPrimary

    val badgeScale = remember { Animatable(if (animated) 1.06f else 1f) }
    val badgeRotation = remember { Animatable(0f) }
    val trophyScale = remember { Animatable(if (animated) 0f else 1f) }
    val decorProgress = remember { Animatable(if (animated) 0f else 1f) }
    val lobeDrift = remember { Animatable(0f) }

    LaunchedEffect(animated) {
        if (!animated) {
            badgeScale.snapTo(1f)
            trophyScale.snapTo(1f)
            decorProgress.snapTo(1f)
            return@LaunchedEffect
        }
        // 底座贯穿全程的舒缓旋转，不抢占前景奖杯的清晰度。
        launch {
            badgeRotation.animateTo(
                targetValue = 45f,
                animationSpec = tween(durationMillis = 1050, easing = LinearEasing)
            )
            badgeRotation.animateTo(
                targetValue = 165f,
                animationSpec = tween(durationMillis = 5200, easing = FastOutSlowInEasing)
            )
        }
        // 阶段 1：饱满停留片刻让用户看到花瓣徽章
        delay(420)
        // 阶段 2：向内收缩蓄力
        badgeScale.animateTo(
            targetValue = 0.62f,
            animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
        )
        // 阶段 3：弹性展开 + 奖杯浮现 + 周围有机色块与圆点绽放
        launch {
            badgeScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.58f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        launch {
            trophyScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        launch {
            decorProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        launch {
            delay(180)
            lobeDrift.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 4800, easing = FastOutSlowInEasing)
            )
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) {
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension * 0.35f
            val badgePath = Path().apply {
                val steps = 180
                for (step in 0..steps) {
                    val angle = step * 2.0 * PI / steps
                    val r = radius * (1f + 0.07f * cos(9 * angle).toFloat())
                    val x = center.x + r * cos(angle).toFloat()
                    val y = center.y + r * sin(angle).toFloat()
                    if (step == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }

            onDrawBehind {
                val dp = decorProgress.value.coerceIn(0f, 1.25f)
                val drift = lobeDrift.value

                // 底层深灰有机色块（右上、左下），随绽放向外展开
                if (dp > 0.01f) {
                    val alpha = (dp * 0.45f).coerceIn(0f, 0.45f)
                    val spread = 0.45f + 0.55f * dp
                    withTransform({
                        translate(
                            left = (size.width * 0.21f) * spread,
                            top = (-size.height * 0.14f) * spread
                        )
                        rotate(degrees = -26f + drift * 6f, pivot = center)
                        scale(scaleX = dp, scaleY = dp, pivot = center)
                    }) {
                        drawOval(
                            color = pebble.copy(alpha = alpha),
                            topLeft = Offset(center.x - size.width * 0.19f, center.y - size.height * 0.27f),
                            size = Size(size.width * 0.38f, size.height * 0.54f)
                        )
                    }
                    withTransform({
                        translate(
                            left = (-size.width * 0.21f) * spread,
                            top = (size.height * 0.16f) * spread
                        )
                        rotate(degrees = -30f - drift * 6f, pivot = center)
                        scale(scaleX = dp, scaleY = dp, pivot = center)
                    }) {
                        drawOval(
                            color = pebble.copy(alpha = alpha),
                            topLeft = Offset(center.x - size.width * 0.20f, center.y - size.height * 0.24f),
                            size = Size(size.width * 0.40f, size.height * 0.48f)
                        )
                    }
                }

                // 中层主波浪花瓣徽章
                withTransform({
                    rotate(badgeRotation.value, center)
                    scale(badgeScale.value, badgeScale.value, center)
                }) {
                    drawPath(badgePath, primary)
                }

                // 叠加在花瓣边缘的柔和半透明色块与小圆点，还原视频里的双色重叠层次
                if (dp > 0.01f) {
                    val lobeAlpha = (dp * 0.48f).coerceIn(0f, 0.48f)
                    val dotAlpha = dp.coerceIn(0f, 1f)
                    val spread = 0.35f + 0.65f * dp

                    // 右上 & 左下半透明重叠色块
                    withTransform({
                        translate(
                            left = (size.width * 0.14f) * spread,
                            top = (-size.height * 0.09f) * spread
                        )
                        rotate(degrees = 24f + drift * 10f, pivot = center)
                        scale(scaleX = dp, scaleY = dp, pivot = center)
                    }) {
                        drawOval(
                            color = lobeTint.copy(alpha = lobeAlpha),
                            topLeft = Offset(center.x - size.width * 0.16f, center.y - size.height * 0.21f),
                            size = Size(size.width * 0.32f, size.height * 0.42f)
                        )
                    }
                    withTransform({
                        translate(
                            left = (-size.width * 0.14f) * spread,
                            top = (size.height * 0.10f) * spread
                        )
                        rotate(degrees = 20f - drift * 10f, pivot = center)
                        scale(scaleX = dp, scaleY = dp, pivot = center)
                    }) {
                        drawOval(
                            color = lobeTint.copy(alpha = lobeAlpha),
                            topLeft = Offset(center.x - size.width * 0.17f, center.y - size.height * 0.20f),
                            size = Size(size.width * 0.34f, size.height * 0.40f)
                        )
                    }

                    // 左上双圆点（灰底圆 + 亮蓝圆重叠）
                    drawCircle(
                        color = pebble.copy(alpha = 0.46f * dotAlpha),
                        radius = radius * 0.24f * dp,
                        center = Offset(
                            center.x - size.width * 0.32f * spread,
                            center.y - size.height * 0.27f * spread
                        )
                    )
                    drawCircle(
                        color = lobeTint.copy(alpha = 0.92f * dotAlpha),
                        radius = radius * 0.19f * dp,
                        center = Offset(
                            center.x - size.width * 0.25f * spread,
                            center.y - size.height * 0.30f * spread
                        )
                    )
                    // 右下亮蓝小圆点
                    drawCircle(
                        color = lobeTint.copy(alpha = 0.92f * dotAlpha),
                        radius = radius * 0.21f * dp,
                        center = Offset(
                            center.x + size.width * 0.31f * spread,
                            center.y + size.height * 0.24f * spread
                        )
                    )
                }
            }
        })

        // 正向奖杯图标：清晰端正，弹性缩放浮现
        Icon(
            imageVector = Icons.Rounded.EmojiEvents,
            contentDescription = null,
            tint = trophyTint,
            modifier = Modifier
                .fillMaxSize(0.36f)
                .graphicsLayer {
                    val s = trophyScale.value.coerceAtLeast(0f)
                    scaleX = s
                    scaleY = s
                    alpha = s.coerceIn(0f, 1f)
                }
        )
    }
}
