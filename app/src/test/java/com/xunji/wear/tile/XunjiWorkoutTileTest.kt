package com.xunji.wear.tile

import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutPlan
import org.junit.Assert.assertEquals
import org.junit.Test

class XunjiWorkoutTileTest {

    @Test
    fun sortPlansForTilePrioritizesTemplatesBeforeTodayTrains() {
        val todayPlan = WorkoutPlan(
            id = "today_1",
            sourceType = PlanSourceType.TODAY_TRAIN,
            title = "胸肩三头强化",
            dateStr = "2026-12-14",
            movements = emptyList(),
            updatedAtMillis = 500L
        )
        val tplA = WorkoutPlan(
            id = "tpl_a",
            sourceType = PlanSourceType.AGENT_TEMPLATE,
            title = "推 A",
            dateStr = "2026-12-14",
            movements = emptyList(),
            updatedAtMillis = 300L
        )
        val tplB = WorkoutPlan(
            id = "tpl_b",
            sourceType = PlanSourceType.AGENT_TEMPLATE,
            title = "拉 A",
            dateStr = "2026-12-14",
            movements = emptyList(),
            updatedAtMillis = 200L
        )

        val sorted = XunjiWorkoutTileService.sortPlansForTile(listOf(todayPlan, tplB, tplA))
        assertEquals(listOf("tpl_a", "tpl_b", "today_1"), sorted.map { it.id })
    }
}
