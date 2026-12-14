package com.xunji.wear.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material3.ButtonDefaults.filledButtonColors
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.buttonGroup
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.xunji.wear.MainActivity
import com.xunji.wear.XunjiWearApp
import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.withContext

/**
 * 训记全屏圆屏功能块（Wear OS Material 3 Expressive Tile）：
 * 参考系统「锻炼」功能块：顶部标题 + 中央三列竖向大胶囊快速选择训练模板 + 底部弧形「更多」EdgeButton。
 */
class XunjiWorkoutTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest
    ): ListenableFuture<TileBuilders.Tile> = serviceScope.future {
        val container = (applicationContext as? XunjiWearApp)?.container
        val activeTitle = container?.workoutController?.currentStructure()?.session?.title
        val plans = runCatching {
            withContext(Dispatchers.IO) {
                container?.repository?.allPlansFlow?.first().orEmpty()
            }
        }.getOrDefault(emptyList())

        val orderedPlans = sortPlansForTile(plans)

        val rootLayout = materialScope(
            context = this@XunjiWorkoutTileService,
            deviceConfiguration = requestParams.deviceConfiguration,
            allowDynamicTheme = true
        ) {
            buildTileLayout(
                context = this@XunjiWorkoutTileService,
                activeTitle = activeTitle,
                plans = orderedPlans
            )
        }

        TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(FRESHNESS_INTERVAL_MS)
            .setTileTimeline(
                TimelineBuilders.Timeline.fromLayoutElement(rootLayout)
            )
            .build()
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> = serviceScope.future {
        ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .build()
    }

    private fun MaterialScope.buildTileLayout(
        context: Context,
        activeTitle: String?,
        plans: List<WorkoutPlan>
    ): LayoutElementBuilders.LayoutElement {
        val openHomeClickable = clickable(
            action = launchMainActivityAction(context),
            id = "open_home"
        )

        if (activeTitle != null) {
            val resumeClickable = clickable(
                action = launchResumeWorkoutAction(context),
                id = "resume_workout"
            )
            return primaryLayout(
                titleSlot = {
                    text(
                        text = "训记 · 训练中".layoutString,
                        typography = Typography.TITLE_SMALL,
                        color = colorScheme.primary,
                        maxLines = 1
                    )
                },
                mainSlot = {
                    button(
                        onClick = resumeClickable,
                        width = expand(),
                        height = expand(),
                        colors = filledButtonColors(),
                        labelContent = {
                            text(
                                text = activeTitle.layoutString,
                                typography = Typography.TITLE_MEDIUM,
                                color = colorScheme.onPrimary,
                                maxLines = 2
                            )
                        },
                        secondaryLabelContent = {
                            text(
                                text = "点击返回训练".layoutString,
                                typography = Typography.LABEL_SMALL,
                                color = colorScheme.onPrimary,
                                maxLines = 1
                            )
                        }
                    )
                },
                bottomSlot = {
                    textEdgeButton(
                        onClick = openHomeClickable,
                        colors = filledTonalButtonColors(),
                        labelContent = {
                            text(
                                text = "更多".layoutString,
                                maxLines = 1
                            )
                        }
                    )
                }
            )
        }

        if (plans.isEmpty()) {
            return primaryLayout(
                titleSlot = {
                    text(
                        text = "训记".layoutString,
                        typography = Typography.TITLE_SMALL,
                        color = colorScheme.onSurface,
                        maxLines = 1
                    )
                },
                mainSlot = {
                    text(
                        text = "打开应用同步模板后\n即可快速开练".layoutString,
                        typography = Typography.BODY_MEDIUM,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                },
                bottomSlot = {
                    textEdgeButton(
                        onClick = openHomeClickable,
                        colors = filledButtonColors(),
                        labelContent = {
                            text(
                                text = "打开训记".layoutString,
                                maxLines = 1
                            )
                        }
                    )
                }
            )
        }

        val quickPlans = plans.take(3)
        val scope = this
        return primaryLayout(
            titleSlot = {
                text(
                    text = "训记".layoutString,
                    typography = Typography.TITLE_SMALL,
                    color = colorScheme.onSurface,
                    maxLines = 1
                )
            },
            mainSlot = {
                buildTemplateRow(
                    scope = scope,
                    context = context,
                    rowPlans = quickPlans,
                    highlightIndex = if (quickPlans.size == 3) 1 else 0,
                    showSets = true,
                    idPrefix = "row0"
                )
            },
            bottomSlot = {
                textEdgeButton(
                    onClick = openHomeClickable,
                    colors = filledTonalButtonColors(),
                    labelContent = {
                        text(
                            text = "更多".layoutString,
                            maxLines = 1
                        )
                    }
                )
            }
        )
    }

    private fun buildTemplateRow(
        scope: MaterialScope,
        context: Context,
        rowPlans: List<WorkoutPlan>,
        highlightIndex: Int,
        showSets: Boolean,
        idPrefix: String
    ): LayoutElementBuilders.LayoutElement = scope.buttonGroup(
        height = expand()
    ) {
        rowPlans.forEachIndexed { index, plan ->
            val isHighlighted = index == highlightIndex
            val btnColors = if (isHighlighted) {
                scope.filledButtonColors()
            } else {
                scope.filledTonalButtonColors()
            }
            val labelColor = if (isHighlighted) {
                scope.colorScheme.onPrimary
            } else {
                scope.colorScheme.onSecondaryContainer
            }
            buttonGroupItem {
                scope.button(
                    onClick = clickable(
                        action = launchPlanAction(context, plan.id),
                        id = "${idPrefix}_${index}_${plan.id}"
                    ),
                    width = expand(),
                    height = expand(),
                    shape = scope.shapes.full,
                    colors = btnColors,
                    labelContent = {
                        scope.text(
                            text = plan.title.take(4).layoutString,
                            typography = Typography.LABEL_MEDIUM,
                            color = labelColor,
                            maxLines = 1
                        )
                    },
                    secondaryLabelContent = if (showSets) {
                        {
                            scope.text(
                                text = "${plan.totalSets}组".layoutString,
                                typography = Typography.LABEL_SMALL,
                                color = labelColor,
                                maxLines = 1
                            )
                        }
                    } else null
                )
            }
        }
    }

    private fun launchMainActivityAction(context: Context): ActionBuilders.LaunchAction =
        ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(context.packageName)
                    .setClassName(MainActivity::class.java.name)
                    .build()
            )
            .build()

    private fun launchPlanAction(context: Context, planId: String): ActionBuilders.LaunchAction =
        ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(context.packageName)
                    .setClassName(MainActivity::class.java.name)
                    .addKeyToExtraMapping(
                        MainActivity.EXTRA_OPEN_PLAN_ID,
                        ActionBuilders.AndroidStringExtra.Builder().setValue(planId).build()
                    )
                    .build()
            )
            .build()

    private fun launchResumeWorkoutAction(context: Context): ActionBuilders.LaunchAction =
        ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(context.packageName)
                    .setClassName(MainActivity::class.java.name)
                    .addKeyToExtraMapping(
                        MainActivity.EXTRA_RESUME_WORKOUT,
                        ActionBuilders.AndroidBooleanExtra.Builder().setValue(true).build()
                    )
                    .build()
            )
            .build()

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val FRESHNESS_INTERVAL_MS = 30 * 60 * 1000L

        /** 功能块优先展示模板库（方便快速选模板开练），其次展示今日训练。 */
        internal fun sortPlansForTile(plans: List<WorkoutPlan>): List<WorkoutPlan> =
            plans.sortedWith(
                compareBy<WorkoutPlan> { if (it.sourceType == PlanSourceType.AGENT_TEMPLATE) 0 else 1 }
                    .thenByDescending { it.updatedAtMillis }
            )

        fun requestUpdateSafely(context: Context) {
            runCatching {
                getUpdater(context.applicationContext)
                    .requestUpdate(XunjiWorkoutTileService::class.java)
            }
        }
    }
}
