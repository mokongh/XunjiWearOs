package com.xunji.wear.ui.preview

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.xunji.wear.data.model.WorkoutPlan
import com.xunji.wear.data.repository.XunjiRepository
import kotlinx.coroutines.CancellationException

@Composable
fun PlanMovementsScreen(
    planId: String,
    repository: XunjiRepository,
    onBack: () -> Unit
) {
    var plan by remember(planId) { mutableStateOf<WorkoutPlan?>(null) }
    var isLoading by remember(planId) { mutableStateOf(true) }
    var error by remember(planId) { mutableStateOf<String?>(null) }

    LaunchedEffect(planId) {
        try {
            plan = repository.getPlanById(planId)
            if (plan == null) error = "计划已不可用，请返回重新选择"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "未能加载动作，请返回重试"
        } finally {
            isLoading = false
        }
    }

    PlanMovementsContent(plan, isLoading, error, onBack)
}

@Composable
internal fun PlanMovementsContent(
    plan: WorkoutPlan?,
    isLoading: Boolean = false,
    error: String? = null,
    onBack: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = onBack,
                modifier = Modifier.scrollable(
                    state = listState,
                    orientation = Orientation.Vertical,
                    reverseDirection = true,
                    overscrollEffect = rememberOverscrollEffect()
                )
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回准备页")
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "header") {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("当前计划动作")
                }
            }
            plan?.let {
                item(key = "plan_title") {
                    Text(
                        text = it.title,
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                }
            }
            if (isLoading || error != null || plan?.movements.isNullOrEmpty()) {
                item(key = "status") {
                    Text(
                        text = when {
                            isLoading -> "加载动作中…"
                            error != null -> error
                            else -> "此计划暂无动作"
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    )
                }
            } else {
                itemsIndexed(
                    items = plan.movements,
                    key = { index, movement -> "${index}_${movement.name}" }
                ) { index, movement ->
                    MovementRow(index, movement, transformationSpec)
                }
            }
        }
    }
}
