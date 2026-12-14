package com.xunji.wear.core.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Derives a living spectrum color list purely from the watch's active Material 3 color scheme.
 * Shifts smoothly toward error/tertiary hues during the final 10 seconds of rest.
 */
@Composable
fun rememberDynamicSpectrumColors(isUrgent: Boolean): List<Color> {
    val scheme = MaterialTheme.colorScheme
    val c1 by animateColorAsState(
        targetValue = if (isUrgent) scheme.error else scheme.primary,
        animationSpec = tween(450),
        label = "SpectrumColor1"
    )
    val c3 by animateColorAsState(
        targetValue = if (isUrgent) scheme.primary else scheme.secondary,
        animationSpec = tween(450),
        label = "SpectrumColor3"
    )
    // tertiery 与紧急状态无关，不再为它跑一条永远不变的颜色动画。
    val c2 = scheme.tertiary
    // 颜色只在主题/紧急状态变化时改变，避免每次重组都新建 List（每秒至少一次）。
    return remember(c1, c2, c3) { listOf(c1, c2, c3, c1) }
}

/** 动态主题倒计时环；最后十秒切换警示色波浪，静止时不驱动帧动画。 */
@Composable
fun SpectrumCountdownArc(
    progress: () -> Float,
    isUrgent: Boolean,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 7.dp
) {
    val indicatorColor = if (isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val progressState = rememberUpdatedState(progress)

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val strokePx = strokeWidth.toPx()
                val inset = strokePx / 2f + 4.dp.toPx()
                val arcDiameter = (size.minDimension - inset * 2f).coerceAtLeast(0f)
                val center = Offset(size.width / 2f, size.height / 2f)
                val topLeft = Offset((size.width - arcDiameter) / 2f, (size.height - arcDiameter) / 2f)
                val arcSize = Size(arcDiameter, arcDiameter)
                val radius = arcDiameter / 2f
                val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)

                onDrawBehind {
                    if (arcDiameter <= 0f) return@onDrawBehind

                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke
                    )

                    val progressValue = progressState.value().coerceIn(0f, 1f)
                    val sweepAngle = progressValue * 360f
                    if (sweepAngle <= 0.5f) return@onDrawBehind

                        drawArc(
                            color = indicatorColor,
                            startAngle = -90f,
                            sweepAngle = sweepAngle,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke
                        )
                }
            }
    )
}

/**
 * One-shot edge spectrum pulse triggered when the user completes a set.
 */
@Composable
fun CompletionEdgePulse(
    triggerKey: Int,
    modifier: Modifier = Modifier
) {
    if (triggerKey <= 0) return
    val spectrumColors = rememberDynamicSpectrumColors(isUrgent = false)
    val colorsState = rememberUpdatedState(spectrumColors)
    val pulse = remember { Animatable(0f) }
    // 动画结束后直接退出组合，避免每帧读 Animatable.value 造成整段重组。
    var finished by remember { mutableStateOf(false) }

    LaunchedEffect(triggerKey) {
        finished = false
        pulse.snapTo(0f)
        pulse.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
        )
        finished = true
    }

    if (finished) return

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val center = Offset(size.width / 2f, size.height / 2f)
                // 一次构建，逐帧只改 alpha
                val brush = Brush.sweepGradient(colors = colorsState.value, center = center)
                onDrawBehind {
                    val value = pulse.value
                    if (value >= 0.99f) return@onDrawBehind
                    val alpha = (1f - value) * 0.65f
                    val strokePx = (14.dp.toPx() * (1f - value * 0.5f)).coerceAtLeast(2f)
                    val inset = strokePx / 2f
                    val diameter = size.minDimension - inset * 2f
                    if (diameter <= 0f) return@onDrawBehind
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    drawArc(
                        brush = brush,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = Size(diameter, diameter),
                        alpha = alpha,
                        style = Stroke(width = strokePx)
                    )
                }
            }
    )
}

/**
 * Subtle rotating edge halo shown while syncing plans with Xunji servers.
 */
@Composable
fun SyncingEdgeHalo(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    val spectrumColors = rememberDynamicSpectrumColors(isUrgent = false)
    val colorsState = rememberUpdatedState(spectrumColors)
    val transition = rememberInfiniteTransition(label = "SyncHalo")
    val angle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "SyncHaloAngle"
    )

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val strokePx = 3.dp.toPx()
                val inset = strokePx / 2f + 1.dp.toPx()
                val diameter = (size.minDimension - inset * 2f).coerceAtLeast(0f)
                val center = Offset(size.width / 2f, size.height / 2f)
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val colors = colorsState.value
                val brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        colors[0].copy(alpha = 0.85f),
                        colors[1].copy(alpha = 0.7f),
                        Color.Transparent
                    ),
                    center = center
                )
                onDrawBehind {
                    if (diameter <= 0f) return@onDrawBehind
                    rotate(degrees = angle.value, pivot = center) {
                        drawArc(
                            brush = brush,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = Size(diameter, diameter),
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                }
            }
    )
}

/**
 * Restrained top radial aura for summary / hero screens, derived from watch theme colors.
 */
@Composable
fun ExpressiveSummaryAura(
    modifier: Modifier = Modifier
) {
    val primaryState = rememberUpdatedState(MaterialTheme.colorScheme.primary)
    val tertiaryState = rememberUpdatedState(MaterialTheme.colorScheme.tertiary)

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val topCenter = Offset(size.width * 0.5f, size.height * 0.14f)
                val radius = size.minDimension * 0.58f
                val brush = Brush.radialGradient(
                    colors = listOf(
                        primaryState.value.copy(alpha = 0.24f),
                        tertiaryState.value.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = topCenter,
                    radius = radius
                )
                onDrawBehind {
                    drawCircle(brush = brush, radius = radius, center = topCenter)
                }
            }
    )
}

/**
 * Gently pulsing heart icon synced loosely to the user's live heart rate BPM,
 * tinted with the active watch color scheme's expressive error/heart accent.
 */
@Composable
fun PulsingHeartIcon(
    bpm: Int?,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
    tint: Color = MaterialTheme.colorScheme.error
) {
    val cycleMs = if (bpm != null && bpm in 40..210) {
        (60_000 / bpm).coerceIn(320, 1200)
    } else {
        1100
    }
    val transition = rememberInfiniteTransition(label = "HeartPulse")
    val scale = transition.animateFloat(
        initialValue = 0.92f,
        targetValue = if (bpm != null) 1.14f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMs / 2, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "HeartScale"
    )

    Icon(
        imageVector = Icons.Rounded.Favorite,
        contentDescription = "心率",
        tint = tint,
        modifier = modifier
            .size(size)
            // 在 layer 阶段读取动画值，缩放动画不再每帧触发重组。
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
    )
}

/**
 * Google Health / Wear OS 6 circular tonal badge for workout cards, categories, and stats.
 */
@Composable
fun TonalIconBadge(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    badgeSize: Dp = 32.dp,
    iconSize: Dp = 18.dp
) {
    Box(
        modifier = modifier
            .size(badgeSize)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Compact Google Health style pill badge for status labels (e.g. warmup, active, source type).
 */
@Composable
fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Google Health style compact metric tile for 2-column summary & pre-workout stats.
 */
@Composable
fun HealthMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyExtraSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.numeralExtraSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 参考 Google 锻炼 App「训练中」页面的左边缘仪表：
 * 一段贴着表盘左侧的大半径圆弧，末端是一个亮点，弧长表示进度。
 *
 * 弧心放在屏幕右侧外部，只露出最左侧的一小段，因此视觉上像一条沿表盘边缘的曲线。
 */
@Composable
fun LeftEdgeGauge(
    progress: Float,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 6.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    val colorState = rememberUpdatedState(color)
    val trackState = rememberUpdatedState(trackColor)
    val progressState = rememberUpdatedState(progress)

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val strokePx = strokeWidth.toPx()
                val radius = size.height * 0.9f
                val center = Offset(size.width * 0.9f, size.height * 0.5f)
                val arcSize = Size(radius * 2f, radius * 2f)
                val topLeft = Offset(center.x - radius, center.y - radius)

                onDrawBehind {
                    drawArc(
                        color = trackState.value,
                        startAngle = START_ANGLE,
                        sweepAngle = FULL_SWEEP,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )

                    val p = progressState.value.coerceIn(0f, 1f)
                    if (p <= 0.001f) return@onDrawBehind

                    drawArc(
                        color = colorState.value,
                        startAngle = START_ANGLE,
                        sweepAngle = FULL_SWEEP * p,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )

                    val angleRad = (START_ANGLE + FULL_SWEEP * p) * (PI / 180.0)
                    val dot = Offset(
                        x = center.x + (radius * cos(angleRad)).toFloat(),
                        y = center.y + (radius * sin(angleRad)).toFloat()
                    )
                    drawCircle(color = colorState.value, radius = strokePx * 1.15f, center = dot)
                }
            }
    )
}

private const val START_ANGLE = 160f
private const val FULL_SWEEP = 40f

/**
 * Google 锻炼 App 底部的分页圆点。
 */
@Composable
fun PageDots(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            val active = index == current
            Box(
                modifier = Modifier
                    .size(if (active) 6.dp else 4.dp)
                    .clip(CircleShape)
                    .background(
                        if (active) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    )
            )
        }
    }
}

/**
 * 结束页的旋转徽章外环：一圈细环 + 三个轨道小点，整体缓慢旋转。
 *
 * 与其它自绘组件一致：Brush 只在尺寸变化时构建，旋转角在绘制阶段读取，
 * 60fps 旋转不会触发重组；`animated = false`（如 Ambient）时完全不驱动动画。
 */
@Composable
fun CelebrationSpinner(
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    rotationMillis: Int = 6000,
    ringColor: Color = MaterialTheme.colorScheme.primary,
    accentColor: Color = MaterialTheme.colorScheme.tertiary
) {
    val angleState: State<Float> = if (animated) {
        val transition = rememberInfiniteTransition(label = "CelebrationRing")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = rotationMillis, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "CelebrationRingAngle"
        )
    } else {
        remember { mutableStateOf(0f) }
    }
    val ringState = rememberUpdatedState(ringColor)
    val accentState = rememberUpdatedState(accentColor)

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val strokePx = 2.dp.toPx()
                val radius = (size.minDimension - strokePx) / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                val orbitBrush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        ringState.value.copy(alpha = 0.9f),
                        accentState.value.copy(alpha = 0.9f),
                        Color.Transparent
                    ),
                    center = center
                )
                onDrawBehind {
                    if (radius <= 0f) return@onDrawBehind
                    drawCircle(
                        color = ringState.value.copy(alpha = 0.14f),
                        radius = radius,
                        center = center,
                        style = Stroke(width = strokePx)
                    )
                    rotate(degrees = angleState.value, pivot = center) {
                        drawCircle(
                            brush = orbitBrush,
                            radius = radius,
                            center = center,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        repeat(3) { index ->
                            val angleRad = (index * 120f) * (PI / 180.0)
                            drawCircle(
                                color = if (index == 0) accentState.value else ringState.value,
                                radius = strokePx * 1.25f,
                                center = Offset(
                                    x = center.x + (radius * cos(angleRad)).toFloat(),
                                    y = center.y + (radius * sin(angleRad)).toFloat()
                                )
                            )
                        }
                    }
                }
            }
    )
}
