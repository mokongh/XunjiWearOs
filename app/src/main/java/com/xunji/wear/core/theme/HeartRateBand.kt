package com.xunji.wear.core.theme

import androidx.compose.ui.graphics.Color

enum class HeartRateBand(val label: String, val color: Color) {
    LOW("低档心率", Color(0xFF8BAEFF)),
    MEDIUM("中档心率", Color(0xFFFFB74D)),
    HIGH("高档心率", Color(0xFFFF7A7A)),
    UNKNOWN("暂未获取心率", Color(0xFFA9B1BE))
}

/** 固定视觉分段，不作医学判断。 */
fun heartRateBand(bpm: Int?): HeartRateBand = when {
    bpm == null || bpm <= 0 -> HeartRateBand.UNKNOWN
    bpm < 100 -> HeartRateBand.LOW
    bpm < 140 -> HeartRateBand.MEDIUM
    else -> HeartRateBand.HIGH
}

/** 固定显示刻度 40–200 bpm，不代表个人极限或医学目标；只限制弧线，不改读数。 */
fun heartRateGaugeProgress(bpm: Int?): Float? =
    bpm?.takeIf { it > 0 }?.let { ((it - 40) / 160f).coerceIn(0f, 1f) }
