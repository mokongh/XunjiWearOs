package com.xunji.wear.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.glance.wear.core.WearWidgetParams
import androidx.glance.wear.tooling.preview.RectangularAllWidgetPreviewParams
import androidx.glance.wear.tooling.preview.RoundAllWidgetPreviewParams
import androidx.glance.wear.tooling.preview.SquircleAllWidgetPreviewParams
import androidx.glance.wear.tooling.preview.WearWidgetPreview

private val sampleWidgetSnapshot = XunjiWidgetSnapshot(
    plans = listOf(
        WidgetPlanSummary(
            id = "today_1",
            title = "胸肩三头强化",
            subtitle = "4动作 · 16组",
            isTodayTrain = true
        ),
        WidgetPlanSummary(
            id = "tpl_1",
            title = "PPL 拉力日模版",
            subtitle = "5动作 · 18组",
            isTodayTrain = false
        )
    )
)

@Preview(
    name = "Squircle",
    device = "spec:width=1000dp,height=1000dp,dpi=320"
)
@Composable
fun XunjiWorkoutWidgetSquirclePreview(
    @PreviewParameter(SquircleAllWidgetPreviewParams::class)
    params: WearWidgetParams
) {
    WearWidgetPreview(XunjiWorkoutWidget(previewSnapshot = sampleWidgetSnapshot), params)
}

@Preview(
    name = "Round",
    device = "spec:width=1000dp,height=1000dp,dpi=320"
)
@Composable
fun XunjiWorkoutWidgetRoundPreview(
    @PreviewParameter(RoundAllWidgetPreviewParams::class)
    params: WearWidgetParams
) {
    WearWidgetPreview(XunjiWorkoutWidget(previewSnapshot = sampleWidgetSnapshot), params)
}

@Preview(
    name = "Widget Preview Asset",
    device = "spec:width=1000dp,height=1000dp,dpi=320"
)
@Composable
fun XunjiWorkoutWidgetCatalogPreview(
    @PreviewParameter(RectangularAllWidgetPreviewParams::class)
    params: WearWidgetParams
) {
    WearWidgetPreview(XunjiWorkoutWidget(previewSnapshot = sampleWidgetSnapshot), params)
}
