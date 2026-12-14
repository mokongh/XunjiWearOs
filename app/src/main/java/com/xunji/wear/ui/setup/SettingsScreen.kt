package com.xunji.wear.ui.setup

import android.app.RemoteInput
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.input.RemoteInputIntentHelper
import com.xunji.wear.core.security.ApiKeyStore
import com.xunji.wear.core.security.UserPreferences
import com.xunji.wear.data.repository.XunjiRepository
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    apiKeyStore: ApiKeyStore,
    onOpenApiConfig: () -> Unit,
    onDone: () -> Unit
) {
    val prefs by apiKeyStore.preferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    val nicknameLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val input = result.data?.let { RemoteInput.getResultsFromIntent(it) }
            ?.getCharSequence(KEY_REMOTE_INPUT)?.toString()
        if (!input.isNullOrBlank()) {
            scope.launch { apiKeyStore.updateNickname(input) }
        }
    }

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
                Icon(Icons.Rounded.Check, contentDescription = "完成")
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("组间休息与提醒")
                }
            }

            item {
                val options = listOf(60, 90, 120, 150, 180)
                Button(
                    onClick = {
                        val nextIdx = (options.indexOf(prefs.defaultRestSeconds) + 1) % options.size
                        scope.launch { apiKeyStore.updateDefaultRestSeconds(options[nextIdx]) }
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    label = { Text("默认组间休息") },
                    secondaryLabel = { Text("${prefs.defaultRestSeconds} 秒（点击切换）") },
                    icon = { Icon(Icons.Rounded.Timer, contentDescription = null) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .transformedHeight(this, transformationSpec)
                        .fillMaxWidth()
                )
            }

            item {
                SwitchButton(
                    checked = prefs.enableVibration,
                    onCheckedChange = { checked ->
                        scope.launch {
                            apiKeyStore.updateFeedbackSettings(
                                enableSound = prefs.enableSound,
                                enableVibration = checked
                            )
                        }
                    },
                    label = { Text("倒计时震动") },
                    icon = { Icon(Icons.Rounded.Vibration, contentDescription = null) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .transformedHeight(this, transformationSpec)
                        .fillMaxWidth()
                )
            }

            // Secondary menu entry placed at the bottom of Settings
            item {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("结束页称呼")
                }
            }

            item {
                FilledTonalButton(
                    onClick = {
                        nicknameLauncher.launch(buildRemoteInputIntent("输入你的称呼（如：Jie）"))
                    },
                    label = { Text("我的称呼") },
                    secondaryLabel = {
                        Text(prefs.nickname.ifBlank { "未设置（点击输入）" })
                    },
                    icon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .transformedHeight(this, transformationSpec)
                        .fillMaxWidth()
                )
            }

            item {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("数据源")
                }
            }

            item {
                val configuredSummary = when {
                    prefs.trainApiKey.isNotBlank() && prefs.templateApiKey.isNotBlank() -> "双 Key 已配置"
                    prefs.trainApiKey.isNotBlank() -> "已配置训练 Key"
                    prefs.templateApiKey.isNotBlank() -> "已配置模版 Key"
                    else -> "未配置"
                }
                FilledTonalButton(
                    onClick = onOpenApiConfig,
                    label = { Text("训记接口配置") },
                    secondaryLabel = { Text(configuredSummary) },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .transformedHeight(this, transformationSpec)
                        .fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Secondary settings menu for managing Xunji Open API Keys and triggering manual sync.
 */
@Composable
fun ApiConfigScreen(
    apiKeyStore: ApiKeyStore,
    repository: XunjiRepository,
    onDone: () -> Unit
) {
    val prefs by apiKeyStore.preferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    var isSyncing by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf<String?>(null) }

    val trainKeyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val input = result.data?.let { RemoteInput.getResultsFromIntent(it) }
            ?.getCharSequence(KEY_REMOTE_INPUT)?.toString()
        if (!input.isNullOrBlank()) {
            scope.launch { apiKeyStore.saveTrainApiKey(input) }
        }
    }

    val templateKeyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val input = result.data?.let { RemoteInput.getResultsFromIntent(it) }
            ?.getCharSequence(KEY_REMOTE_INPUT)?.toString()
        if (!input.isNullOrBlank()) {
            scope.launch { apiKeyStore.saveTemplateApiKey(input) }
        }
    }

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
                Icon(Icons.Rounded.Check, contentDescription = "完成")
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("训记接口配置")
                }
            }

            item {
                FilledTonalButton(
                    onClick = {
                        trainKeyLauncher.launch(buildRemoteInputIntent("输入训练数据 Key (xjllm_...)"))
                    },
                    label = { Text("训练数据 Key") },
                    secondaryLabel = { Text(maskKey(prefs.trainApiKey)) },
                    icon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .transformedHeight(this, transformationSpec)
                        .fillMaxWidth()
                )
            }

            item {
                FilledTonalButton(
                    onClick = {
                        templateKeyLauncher.launch(buildRemoteInputIntent("输入 Agent 模版 Key (xjtpl_...)"))
                    },
                    label = { Text("Agent 模版 Key") },
                    secondaryLabel = { Text(maskKey(prefs.templateApiKey)) },
                    icon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .transformedHeight(this, transformationSpec)
                        .fillMaxWidth()
                )
            }

            item {
                FilledTonalButton(
                    onClick = {
                        if (!isSyncing && prefs.hasAnyApiKey) {
                            scope.launch {
                                isSyncing = true
                                val outcome = repository.refreshPlans(force = true)
                                syncStatus = outcome.message ?: "已同步最新计划"
                                isSyncing = false
                            }
                        }
                    },
                    enabled = prefs.hasAnyApiKey && !isSyncing,
                    label = { Text(if (isSyncing) "同步中…" else "立即同步计划") },
                    secondaryLabel = syncStatus?.let { msg ->
                        {
                            Text(
                                text = msg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .transformedHeight(this, transformationSpec)
                        .fillMaxWidth()
                )
            }
        }
    }
}

private const val KEY_REMOTE_INPUT = "xunji_key_input"

private fun buildRemoteInputIntent(label: String): Intent {
    val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
    val remoteInputs = listOf(
        RemoteInput.Builder(KEY_REMOTE_INPUT)
            .setLabel(label)
            .build()
    )
    return RemoteInputIntentHelper.putRemoteInputsExtra(intent, remoteInputs)
}

private fun maskKey(key: String): String {
    if (key.isBlank()) return "未配置（点击输入）"
    if (key.length <= 10) return "已配置"
    return "${key.take(6)}…${key.takeLast(4)}"
}
