package com.xunji.wear.widget

import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutPlan
import org.junit.Assert.assertEquals
import org.junit.Test

class XunjiWorkoutWidgetTest {

    @Test
    fun sortPlansForWidgetPrioritizesTodayTrainsThenMostRecentTemplates() {
        val olderTemplate = WorkoutPlan(
            id = "tpl_old",
            sourceType = PlanSourceType.AGENT_TEMPLATE,
            title = "腿部强化",
            dateStr = "2026-12-10",
            movements = emptyList(),
            updatedAtMillis = 100L
        )
        val newerTemplate = WorkoutPlan(
            id = "tpl_new",
            sourceType = PlanSourceType.AGENT_TEMPLATE,
            title = "PPL 拉力日",
            dateStr = "2026-12-14",
            movements = emptyList(),
            updatedAtMillis = 300L
        )
        val todayPlan = WorkoutPlan(
            id = "today_1",
            sourceType = PlanSourceType.TODAY_TRAIN,
            title = "胸肩三头强化",
            dateStr = "2026-12-14",
            movements = emptyList(),
            updatedAtMillis = 200L
        )

        val sorted = XunjiWorkoutWidget.sortPlansForWidget(
            listOf(olderTemplate, newerTemplate, todayPlan)
        )

        assertEquals(listOf("today_1", "tpl_new", "tpl_old"), sorted.map { it.id })
    }
}
