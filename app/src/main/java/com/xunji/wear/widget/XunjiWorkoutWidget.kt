package com.xunji.wear.widget

import android.app.PendingIntent
import android.content.Context
import androidx.compose.remote.creation.compose.action.rememberPendingIntentAction
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.background
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.fillMaxWidth
import androidx.compose.remote.creation.compose.modifier.padding
import androidx.compose.remote.creation.compose.state.rc
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.glance.wear.AssociateWithGlanceWearWidget
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.GlanceWearWidgetService
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.WearWidgetDocument
import androidx.glance.wear.core.ContainerInfo
import androidx.glance.wear.core.WearWidgetParams
import androidx.wear.compose.remote.material3.RemoteButton
import androidx.wear.compose.remote.material3.RemoteButtonDefaults
import androidx.wear.compose.remote.material3.RemoteText
import com.xunji.wear.MainActivity
import com.xunji.wear.XunjiWearApp
import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal data class WidgetPlanSummary(
    val id: String,
    val title: String,
    val subtitle: String,
    val isTodayTrain: Boolean
)

internal data class XunjiWidgetSnapshot(
    val activeWorkoutTitle: String? = null,
    val plans: List<WidgetPlanSummary> = emptyList()
)

@AssociateWithGlanceWearWidget(XunjiWorkoutWidget::class)
class XunjiWorkoutWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = XunjiWorkoutWidget()
}

/**
 * 训记快速开始磁贴（Wear OS Widget）：
 * 参考系统「锻炼」磁贴，支持在手表主界面左右滑动直接选择今日训练或模板快速进入开始页。
 */
class XunjiWorkoutWidget internal constructor(
    private val previewSnapshot: XunjiWidgetSnapshot?
) : GlanceWearWidget() {

    constructor() : this(null)

    override suspend fun provideWidgetData(
        context: Context,
        params: WearWidgetParams
    ): WearWidgetData {
        val snapshot = previewSnapshot ?: loadSnapshot(context)
        val isLarge = params.containerType == ContainerInfo.CONTAINER_TYPE_LARGE

        return WearWidgetDocument(
            background = {
                RemoteBox(
                    modifier = RemoteModifier.fillMaxSize()
                        .background(WidgetColors.SurfaceBackground.rc)
                )
            }
        ) {
            XunjiWorkoutWidgetContent(
                snapshot = snapshot,
                isLarge = isLarge
            )
        }
    }

    private suspend fun loadSnapshot(context: Context): XunjiWidgetSnapshot {
        val container = (context.applicationContext as? XunjiWearApp)?.container
            ?: return XunjiWidgetSnapshot()

        val activeTitle = container.workoutController.currentStructure().session?.title
        val plans = runCatching {
            withContext(Dispatchers.IO) {
                container.repository.allPlansFlow.first()
            }
        }.getOrDefault(emptyList())

        val ordered = sortPlansForWidget(plans).map { plan ->
            WidgetPlanSummary(
                id = plan.id,
                title = plan.title,
                subtitle = "${plan.totalMovements}动作 · ${plan.totalSets}组",
                isTodayTrain = plan.sourceType == PlanSourceType.TODAY_TRAIN
            )
        }
        return XunjiWidgetSnapshot(
            activeWorkoutTitle = activeTitle,
            plans = ordered
        )
    }

    companion object {
        internal fun sortPlansForWidget(plans: List<WorkoutPlan>): List<WorkoutPlan> =
            plans.sortedWith(
                compareBy<WorkoutPlan> { if (it.sourceType == PlanSourceType.TODAY_TRAIN) 0 else 1 }
                    .thenByDescending { it.updatedAtMillis }
            )

        suspend fun triggerUpdateAllSafely(context: Context) {
            runCatching {
                XunjiWorkoutWidget().triggerUpdateAll(context.applicationContext)
            }
        }
    }
}

private object WidgetColors {
    val SurfaceBackground = Color(0xFF13161B)
    val PrimaryContainer = Color(0xFFC5DCFF)
    val OnPrimaryContainer = Color(0xFF0A2444)
    val SecondaryContainer = Color(0xFF262C36)
    val OnSurface = Color(0xFFE8ECF4)
    val OnSurfaceVariant = Color(0xFFAAB4C4)
}

@RemoteComposable
@Composable
private fun XunjiWorkoutWidgetContent(
    snapshot: XunjiWidgetSnapshot,
    isLarge: Boolean
) {
    val openHomeAction = rememberPendingIntentAction { ctx ->
        PendingIntent.getActivity(
            ctx,
            REQUEST_OPEN_HOME,
            MainActivity.createOpenHomeIntent(ctx),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    val resumeWorkoutAction = rememberPendingIntentAction { ctx ->
        PendingIntent.getActivity(
            ctx,
            REQUEST_RESUME_WORKOUT,
            MainActivity.createResumeWorkoutIntent(ctx),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    val firstPlan = snapshot.plans.getOrNull(0)
    val secondPlan = snapshot.plans.getOrNull(1)

    val firstPlanAction = rememberPendingIntentAction { ctx ->
        val intent = if (firstPlan != null) {
            MainActivity.createOpenPlanIntent(ctx, firstPlan.id)
        } else {
            MainActivity.createOpenHomeIntent(ctx)
        }
        PendingIntent.getActivity(
            ctx,
            REQUEST_PLAN_FIRST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    val secondPlanAction = rememberPendingIntentAction { ctx ->
        val intent = if (secondPlan != null) {
            MainActivity.createOpenPlanIntent(ctx, secondPlan.id)
        } else {
            MainActivity.createOpenHomeIntent(ctx)
        }
        PendingIntent.getActivity(
            ctx,
            REQUEST_PLAN_SECOND,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    RemoteColumn(
        modifier = RemoteModifier.fillMaxSize()
            .padding(horizontal = if (isLarge) 12.rdp else 10.rdp, vertical = if (isLarge) 10.rdp else 6.rdp),
        verticalArrangement = RemoteArrangement.Center,
        horizontalAlignment = RemoteAlignment.CenterHorizontally
    ) {
        val activeTitle = snapshot.activeWorkoutTitle
        if (activeTitle != null) {
            RemoteText(
                text = "训记 · 训练中".rs,
                color = WidgetColors.PrimaryContainer.rc,
                maxLines = 1,
                modifier = RemoteModifier.padding(bottom = if (isLarge) 6.rdp else 4.rdp)
            )
            RemoteButton(
                onClick = resumeWorkoutAction,
                colors = RemoteButtonDefaults.buttonColors(
                    containerColor = WidgetColors.PrimaryContainer.rc,
                    contentColor = WidgetColors.OnPrimaryContainer.rc
                ),
                modifier = RemoteModifier.fillMaxWidth()
            ) {
                RemoteText(
                    text = activeTitle.rs,
                    color = WidgetColors.OnPrimaryContainer.rc,
                    maxLines = 1
                )
            }
            if (isLarge) {
                RemoteButton(
                    onClick = openHomeAction,
                    colors = RemoteButtonDefaults.buttonColors(
                        containerColor = WidgetColors.SecondaryContainer.rc,
                        contentColor = WidgetColors.OnSurface.rc
                    ),
                    modifier = RemoteModifier.padding(top = 6.rdp)
                ) {
                    RemoteText(
                        text = "全部模板".rs,
                        color = WidgetColors.OnSurface.rc,
                        maxLines = 1
                    )
                }
            }
        } else if (firstPlan == null) {
            RemoteText(
                text = "训记".rs,
                color = WidgetColors.OnSurface.rc,
                maxLines = 1
            )
            if (isLarge) {
                RemoteText(
                    text = "同步后快速选择模板开练".rs,
                    color = WidgetColors.OnSurfaceVariant.rc,
                    maxLines = 1,
                    modifier = RemoteModifier.padding(top = 4.rdp, bottom = 8.rdp)
                )
            }
            RemoteButton(
                onClick = openHomeAction,
                colors = RemoteButtonDefaults.buttonColors(
                    containerColor = WidgetColors.PrimaryContainer.rc,
                    contentColor = WidgetColors.OnPrimaryContainer.rc
                ),
                modifier = RemoteModifier.padding(top = if (isLarge) 2.rdp else 4.rdp)
            ) {
                RemoteText(
                    text = "打开训记".rs,
                    color = WidgetColors.OnPrimaryContainer.rc,
                    maxLines = 1
                )
            }
        } else if (isLarge) {
            RemoteText(
                text = "快速开始训练".rs,
                color = WidgetColors.OnSurfaceVariant.rc,
                maxLines = 1,
                modifier = RemoteModifier.padding(bottom = 6.rdp)
            )
            RemoteButton(
                onClick = firstPlanAction,
                colors = RemoteButtonDefaults.buttonColors(
                    containerColor = WidgetColors.PrimaryContainer.rc,
                    contentColor = WidgetColors.OnPrimaryContainer.rc
                ),
                modifier = RemoteModifier.fillMaxWidth()
            ) {
                RemoteText(
                    text = firstPlan.title.rs,
                    color = WidgetColors.OnPrimaryContainer.rc,
                    maxLines = 1
                )
            }
            if (secondPlan != null) {
                RemoteButton(
                    onClick = secondPlanAction,
                    colors = RemoteButtonDefaults.buttonColors(
                        containerColor = WidgetColors.SecondaryContainer.rc,
                        contentColor = WidgetColors.OnSurface.rc
                    ),
                    modifier = RemoteModifier.fillMaxWidth().padding(top = 6.rdp)
                ) {
                    RemoteText(
                        text = secondPlan.title.rs,
                        color = WidgetColors.OnSurface.rc,
                        maxLines = 1
                    )
                }
            }
            RemoteButton(
                onClick = openHomeAction,
                colors = RemoteButtonDefaults.buttonColors(
                    containerColor = WidgetColors.SecondaryContainer.rc,
                    contentColor = WidgetColors.OnSurfaceVariant.rc
                ),
                modifier = RemoteModifier.padding(top = 6.rdp)
            ) {
                RemoteText(
                    text = "更多模板".rs,
                    color = WidgetColors.OnSurfaceVariant.rc,
                    maxLines = 1
                )
            }
        } else {
            // SMALL 容器：紧凑横向布局，一键启动首选模板或进入全部模板
            RemoteText(
                text = "训记 · 快速训练".rs,
                color = WidgetColors.OnSurfaceVariant.rc,
                maxLines = 1,
                modifier = RemoteModifier.padding(bottom = 4.rdp)
            )
            RemoteRow(
                horizontalArrangement = RemoteArrangement.spacedBy(6.rdp),
                verticalAlignment = RemoteAlignment.CenterVertically
            ) {
                RemoteButton(
                    onClick = firstPlanAction,
                    colors = RemoteButtonDefaults.buttonColors(
                        containerColor = WidgetColors.PrimaryContainer.rc,
                        contentColor = WidgetColors.OnPrimaryContainer.rc
                    )
                ) {
                    RemoteText(
                        text = firstPlan.title.rs,
                        color = WidgetColors.OnPrimaryContainer.rc,
                        maxLines = 1
                    )
                }
                RemoteButton(
                    onClick = openHomeAction,
                    colors = RemoteButtonDefaults.buttonColors(
                        containerColor = WidgetColors.SecondaryContainer.rc,
                        contentColor = WidgetColors.OnSurface.rc
                    )
                ) {
                    RemoteText(
                        text = "更多".rs,
                        color = WidgetColors.OnSurface.rc,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private const val REQUEST_OPEN_HOME = 200
private const val REQUEST_RESUME_WORKOUT = 201
private const val REQUEST_PLAN_FIRST = 202
private const val REQUEST_PLAN_SECOND = 203
