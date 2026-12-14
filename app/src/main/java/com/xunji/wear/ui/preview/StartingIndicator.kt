package com.xunji.wear.ui.preview

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star

// shortcut: Wear 1.6 没有原生 LoadingIndicator, 原生组件可用时替换此四形态实现。
@Composable
internal fun StartingIndicator(modifier: Modifier = Modifier, color: Color, animated: Boolean = true) {
    val morphs = remember {
        val shapes = listOf(
            RoundedPolygon.circle(),
            RoundedPolygon.star(8, innerRadius = 0.72f, rounding = CornerRounding(0.18f)),
            RoundedPolygon(5, rounding = CornerRounding(0.25f)),
            RoundedPolygon.star(4, innerRadius = 0.6f, rounding = CornerRounding(0.22f))
        )
        shapes.indices.map { Morph(shapes[it], shapes[(it + 1) % shapes.size]) }
    }
    val phaseState = if (animated) {
        val transition = rememberInfiniteTransition(label = "StartingIndicatorMorph")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = morphs.size.toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(morphs.size * 650, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "StartingIndicatorPhase"
        )
    } else {
        null
    }
    Spacer(
        modifier = modifier
            .progressSemantics()
            .semantics { contentDescription = "正在开始训练" }
            .drawWithCache {
                val path = Path()
                onDrawBehind {
                    val frame = phaseState?.value ?: 0f
                    val index = frame.toInt().coerceIn(0, morphs.lastIndex)
                    val cubics = morphs[index].asCubics(FastOutSlowInEasing.transform(frame - index))
                    path.reset()
                    cubics.forEachIndexed { i, cubic ->
                        if (i == 0) path.moveTo(cubic.anchor0X, cubic.anchor0Y)
                        path.cubicTo(
                            cubic.control0X, cubic.control0Y, cubic.control1X, cubic.control1Y,
                            cubic.anchor1X, cubic.anchor1Y
                        )
                    }
                    path.close()
                    withTransform({
                        translate(center.x, center.y)
                        rotate(frame * 90f, pivot = Offset.Zero)
                        scale(size.minDimension * 0.42f, size.minDimension * 0.42f, pivot = Offset.Zero)
                    }) {
                        drawPath(path, color)
                    }
                }
            }
    )
}
