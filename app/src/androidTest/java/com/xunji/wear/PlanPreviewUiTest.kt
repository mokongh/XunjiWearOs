package com.xunji.wear

import android.Manifest
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.view.ViewTreeObserver
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.dynamicColorScheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.xunji.wear.core.theme.XunjiWearTheme
import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutPlan
import com.xunji.wear.data.model.WorkoutSetItem
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.service.RestTimerState
import com.xunji.wear.service.WorkoutStructure
import com.xunji.wear.ui.preview.PlanMovementsContent
import com.xunji.wear.ui.preview.PlanPreviewContent
import com.xunji.wear.ui.preview.PlanPreviewStartContent
import com.xunji.wear.ui.workout.RestCountdownView
import com.xunji.wear.ui.workout.ActiveSetView
import com.xunji.wear.ui.workout.MovementPickerOverlay
import com.xunji.wear.ui.workout.WorkoutFinishDialog
import com.xunji.wear.ui.setup.SettingsScreen
import com.xunji.wear.ui.home.EmptySectionCard
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import com.xunji.wear.core.security.ApiKeyStore
import com.xunji.wear.ui.summary.TrophyBadge
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlanPreviewUiTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var activity: MainActivity
    private lateinit var scenario: ActivityScenario<MainActivity>
    private var screenTimeout: String? = null
    private val plan = WorkoutPlan(
        id = "ui-fixture",
        sourceType = PlanSourceType.TODAY_TRAIN,
        title = "胸肩三头强化",
        dateStr = "2026-12-09",
        movements = listOf(
            WorkoutMovementItem(
                name = "平板杠铃卧推",
                restTimeSeconds = 120,
                sets = List(4) { WorkoutSetItem(it, weight = "80", reps = "8") }
            )
        )
    )

    @Before
    fun launch() {
        device.wakeUp()
        screenTimeout = device.executeShellCommand("settings get system screen_off_timeout").trim()
        device.executeShellCommand("settings put system screen_off_timeout 600000")
        Configurator.getInstance().waitForIdleTimeout = 500
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity {
            activity = it
            it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val focused = CountDownLatch(1)
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { if (it) focused.countDown() }
        instrumentation.runOnMainSync {
            activity.window.decorView.viewTreeObserver.addOnWindowFocusChangeListener(listener)
            if (activity.hasWindowFocus()) focused.countDown()
        }
        try {
            assertTrue("测试窗口未获得焦点，无法注入物理输入", focused.await(5, TimeUnit.SECONDS))
        } finally {
            instrumentation.runOnMainSync {
                activity.window.decorView.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
            }
        }
    }

    @After
    fun finish() {
        try {
            if (::scenario.isInitialized) scenario.close()
        } finally {
            screenTimeout?.let { device.executeShellCommand("settings put system screen_off_timeout $it") }
            Configurator.getInstance().waitForIdleTimeout = 10_000
        }
    }

    private fun show(content: @Composable () -> Unit) {
        instrumentation.runOnMainSync {
            activity.setContent {
                XunjiWearTheme {
                    AppScaffold(timeText = { TimeText() }) { content() }
                }
            }
        }
        instrumentation.waitForIdleSync()
        device.waitForIdle()
        val drawn = CountDownLatch(1)
        instrumentation.runOnMainSync {
            activity.window.decorView.postOnAnimation {
                activity.window.decorView.postOnAnimation { drawn.countDown() }
            }
        }
        assertTrue("测试内容未完成绘制", drawn.await(5, TimeUnit.SECONDS))
    }

    private fun screenshot(name: String) {
        device.wakeUp()
        device.waitForIdle(500)
        val file = File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png")
        assertTrue(device.takeScreenshot(file))
    }

    private fun button(label: String): UiObject2 {
        device.wakeUp()
        var node = checkNotNull(device.wait(Until.findObject(By.desc(label)), 5_000))
        while (!node.isClickable && node.isEnabled) node = checkNotNull(node.parent)
        return node
    }

    @Test
    fun themeUsesSystemPaletteWithReadableContentOrExistingFallback() {
        val dynamic = dynamicColorScheme(instrumentation.targetContext)
        assertEquals(device.executeShellCommand("settings get global dynamic_color_theme_enabled").trim() == "1",
            dynamic != null)
        val palette = AtomicReference<androidx.wear.compose.material3.ColorScheme>()
        show {
            val colors = MaterialTheme.colorScheme
            SideEffect { palette.set(colors) }
            Box(Modifier.fillMaxSize().background(colors.primary))
        }
        val actual = checkNotNull(palette.get())
        assertEquals(dynamic?.primary?.toArgb() ?: 0xFFC5DCFF.toInt(), actual.primary.toArgb())
        val pairs = listOf(
            actual.onPrimary to actual.primary,
            actual.onSurface to actual.surfaceContainer,
            actual.onSurfaceVariant to actual.surfaceContainer,
            actual.tertiary to actual.surfaceContainer
        )
        for ((foreground, background) in pairs) {
            assertTrue("主题文字对比度不足",
                androidx.core.graphics.ColorUtils.calculateContrast(
                    foreground.toArgb(), background.toArgb()) >= 4.5)
        }
        val name = if (dynamic == null) "theme-fallback" else "theme-system"
        screenshot(name)
        val bitmap = BitmapFactory.decodeFile(
            File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png").path)
        assertEquals(actual.primary.toArgb(), bitmap.getPixel(device.displayWidth / 2, device.displayHeight / 2))
        bitmap.recycle()
    }

    @Test
    fun previewHasReachablePlanActionsWithoutDuplicateList() {
        val openedMovements = AtomicBoolean()
        val openedSettings = AtomicBoolean()
        show {
            PlanPreviewContent(
                plan = plan,
                isStarting = false,
                onStartClick = { error("UI test must not start a workout") },
                onOpenSettings = { openedSettings.set(true) },
                onOpenMovements = { openedMovements.set(true) }
            )
        }
        val actions = button("当前计划动作")
        val settings = button("设置")
        val start = button("开始训练")
        val titleBounds = checkNotNull(device.findObject(By.text(plan.title))).visibleBounds
        val visualCenter = (start.visibleBounds.top + titleBounds.bottom) / 2
        assertTrue("按钮和计划名应整体居中", kotlin.math.abs(visualCenter - device.displayHeight / 2) <= 24)
        screenshot("plan-preview")
        // 320dpi 时 48dp 触控区域为 96px；相邻区域不能重叠。
        assertTrue(actions.visibleBounds.toString(), actions.visibleBounds.width() >= 96)
        assertTrue(actions.visibleBounds.toString(), actions.visibleBounds.height() >= 96)
        assertTrue(settings.visibleBounds.toString(), settings.visibleBounds.width() >= 96)
        assertTrue(settings.visibleBounds.toString(), settings.visibleBounds.height() >= 96)
        assertTrue(settings.visibleBounds.right <= start.visibleBounds.left)
        assertTrue(start.visibleBounds.right <= actions.visibleBounds.left)
        actions.click()
        device.waitForIdle()
        assertTrue(openedMovements.get())
        assertFalse(openedSettings.get())
        settings.click()
        device.waitForIdle()
        assertTrue(openedSettings.get())
        device.swipe(213, 340, 213, 120, 20)
        device.waitForIdle()
        assertEquals("正常字号无需滚动", titleBounds, checkNotNull(device.findObject(By.text(plan.title))).visibleBounds)
        assertFalse(device.hasObject(By.text("平板杠铃卧推")))
        assertFalse(device.hasObject(By.text("训练内容")))
    }

    @Test
    fun movementsKeepDetailsAndEmptyStateHasBack() {
        val returned = AtomicBoolean()
        show { PlanMovementsContent(plan = plan, onBack = { returned.set(true) }) }
        assertTrue(device.wait(Until.hasObject(By.text("当前计划动作")), 5_000))
        assertTrue(device.wait(Until.hasObject(By.text("平板杠铃卧推")), 5_000))
        assertTrue(device.hasObject(By.textContains("4 组")))
        assertTrue(device.hasObject(By.textContains("80")))
        screenshot("plan-movements")
        show {
            PlanMovementsContent(plan = plan.copy(movements = emptyList()), onBack = { returned.set(true) })
        }
        assertTrue(device.wait(Until.hasObject(By.text("此计划暂无动作")), 5_000))
        screenshot("plan-movements-empty")
        val back = device.wait(Until.findObject(By.desc("返回准备页")), 5_000)
        checkNotNull(back)
        back.click()
        device.waitForIdle()
        assertEquals(true, returned.get())
    }

    @Test
    fun permissionWaitKeepsStartColorAndHeroPosition() {
        val requesting = mutableStateOf(false)
        val starting = mutableStateOf(false)
        show {
            PlanPreviewContent(
                plan = plan,
                isStarting = starting.value,
                isRequestingPermissions = requesting.value,
                onStartClick = {},
                onOpenSettings = {},
                onOpenMovements = {}
            )
        }
        val idleBounds = button("开始训练").visibleBounds
        val titleBounds = checkNotNull(device.findObject(By.text(plan.title))).visibleBounds
        val file = File(instrumentation.targetContext.getExternalFilesDir(null), "preview-state.png")
        assertTrue(device.takeScreenshot(file))
        val idle = BitmapFactory.decodeFile(file.path)
        // 取播放图标外、按钮内的像素，比较等待权限时的实际背景。
        val x = idleBounds.centerX()
        val y = idleBounds.bottom - 20
        val idleColor = idle.getPixel(x, y)
        instrumentation.runOnMainSync { requesting.value = true }
        assertTrue(device.wait(Until.hasObject(By.text("等待权限确认…")), 5_000))
        assertEquals(idleBounds, button("开始训练").visibleBounds)
        assertEquals(titleBounds, checkNotNull(device.findObject(By.text(plan.title))).visibleBounds)
        assertTrue(device.takeScreenshot(file))
        val pending = BitmapFactory.decodeFile(file.path)
        assertEquals(idleColor, pending.getPixel(x, y))
        screenshot("plan-preview-permission-wait")
        instrumentation.runOnMainSync {
            requesting.value = false
            starting.value = true
        }
        assertTrue(device.wait(Until.hasObject(By.desc("正在开始训练")), 5_000))
        assertEquals(titleBounds, checkNotNull(device.findObject(By.text(plan.title))).visibleBounds)
        screenshot("plan-preview-starting")
        idle.recycle()
        pending.recycle()
    }

    @Test
    fun instantStartDrawsLoadingBeforeSingleNavigationWithWearTransition() {
        listOf(
            "android.permission.health.READ_HEART_RATE",
            Manifest.permission.ACTIVITY_RECOGNITION,
            Manifest.permission.POST_NOTIFICATIONS
        ).forEach {
            instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, it)
        }
        val commits = AtomicInteger()
        val navigations = AtomicInteger()
        val pendingDraws = AtomicInteger()
        val drawsAtNavigation = AtomicInteger()
        val startTime = java.util.concurrent.atomic.AtomicLong()
        val navigationTime = java.util.concurrent.atomic.AtomicLong()
        val drawListener = ViewTreeObserver.OnDrawListener {
            if (commits.get() > 0 && navigations.get() == 0) pendingDraws.incrementAndGet()
        }
        instrumentation.runOnMainSync {
            activity.window.decorView.viewTreeObserver.addOnDrawListener(drawListener)
        }
        try {
            show {
                val nav = rememberSwipeDismissableNavController()
                SwipeDismissableNavHost(navController = nav, startDestination = "home") {
                    composable("home") { Text("首页测试") }
                    composable("preview") {
                        PlanPreviewStartContent(
                            plan = plan,
                            onStartWorkout = {
                                startTime.set(SystemClock.uptimeMillis())
                                commits.incrementAndGet()
                            },
                            onWorkoutStarted = {
                                drawsAtNavigation.set(pendingDraws.get())
                                navigationTime.set(SystemClock.uptimeMillis())
                                navigations.incrementAndGet()
                                nav.navigate("workout") { popUpTo("home") { inclusive = false } }
                            },
                            onOpenSettings = {}, onOpenMovements = {}
                        )
                    }
                    composable("workout") {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxSize(),
                            contentAlignment = androidx.compose.ui.Alignment.Center
                        ) { Text("训练页已进入") }
                    }
                }
                LaunchedEffect(Unit) { nav.navigate("preview") }
            }
            val bounds = button("开始训练").visibleBounds
            Configurator.getInstance().waitForIdleTimeout = 0
            device.click(bounds.centerX(), bounds.centerY())
            assertTrue("即时成功也必须显示加载态",
                device.wait(Until.hasObject(By.desc("正在开始训练")), 5_000))
            device.click(bounds.centerX(), bounds.centerY())
            assertEquals(1, commits.get())
            assertTrue(device.takeScreenshot(File(instrumentation.targetContext.getExternalFilesDir(null),
                "instant-start-loading.png")))
            assertTrue(device.wait(Until.hasObject(By.text("训练页已进入")), 5_000))
            assertTrue(device.takeScreenshot(File(instrumentation.targetContext.getExternalFilesDir(null),
                "instant-start-wear-enter.png")))
            device.waitForIdle()
            assertEquals(1, navigations.get())
            assertTrue("导航前加载态至少绘制两帧", drawsAtNavigation.get() >= 2)
            assertTrue("快启动保留短暂可感知反馈", navigationTime.get() - startTime.get() >= 350)
            device.pressBack()
            assertTrue(device.wait(Until.hasObject(By.text("首页测试")), 5_000))
            assertFalse(device.hasObject(By.desc("开始训练")))
        } finally {
            Configurator.getInstance().waitForIdleTimeout = 500
            instrumentation.runOnMainSync {
                activity.window.decorView.viewTreeObserver.removeOnDrawListener(drawListener)
            }
        }
    }

    @Test
    fun startFlowCommitsOnceAfterPermissionDecision() {
        // 默认验证已授权；外部先撤销权限，再传 allow/deny 验证系统弹窗路径。
        val decision = InstrumentationRegistry.getArguments().getString("permissionDecision") ?: "granted"
        if (decision == "granted") {
            listOf(
                "android.permission.health.READ_HEART_RATE",
                Manifest.permission.ACTIVITY_RECOGNITION,
                Manifest.permission.POST_NOTIFICATIONS
            ).forEach {
                instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, it)
            }
        }
        val commits = AtomicInteger()
        val navigations = AtomicInteger()
        show {
            PlanPreviewStartContent(
                plan = plan,
                onStartWorkout = { commits.incrementAndGet() },
                onWorkoutStarted = { navigations.incrementAndGet() },
                onOpenSettings = {},
                onOpenMovements = {}
            )
        }
        val startedAt = SystemClock.uptimeMillis()
        button("开始训练").click()
        var dialogs = 0
        val deadline = startedAt + 20_000
        while (navigations.get() == 0 && SystemClock.uptimeMillis() < deadline) {
            // Wear 的权限页使用 Compose，没有手机权限页的 resource-id。
            val label = if (decision == "deny") "(?i)(Don.t allow|Deny|不允许|拒绝)" else {
                "(?i)(Allow|While using.*|允许|使用应用时|仅在使用.*)"
            }
            val choice = device.wait(Until.findObject(
                By.pkg(Pattern.compile(".*(permissioncontroller|healthconnect\\.controller)"))
                    .text(Pattern.compile(label))
            ), 250)
            if (choice != null) {
                assertFalse("已授权路径不应启动权限 UI", decision == "granted")
                try {
                    val bounds = choice.visibleBounds
                    device.click(bounds.centerX(), bounds.centerY())
                    dialogs++
                } catch (_: StaleObjectException) {
                    // 权限页正在切到下一项，重新查找当前页面。
                }
            }
        }
        if (decision == "allow" || decision == "deny") {
            assertTrue("应实际经过系统权限弹窗", dialogs > 0)
        } else {
            assertEquals("已授权或永久拒绝时不应出现权限弹窗", 0, dialogs)
        }
        screenshot("start-flow-$decision")
        assertEquals(1, commits.get())
        assertEquals(1, navigations.get())
    }

    @Test
    fun restActionsAreReachableAndStayInsideRoundDisplay() {
        val added = AtomicBoolean()
        val subtracted = AtomicBoolean()
        val skipped = AtomicBoolean()
        show {
            RestCountdownView(
                structure = WorkoutStructure(
                    session = WorkoutSession(
                        sessionId = "ui-rest", planId = plan.id, sourceType = plan.sourceType,
                        title = plan.title, dateStr = plan.dateStr, startTimeMillis = 0L,
                        movements = plan.movements, clientRequestId = "ui-rest"
                    ),
                    isResting = true
                ),
                restTimerFlow = flowOf(RestTimerState(isRunning = true, totalSeconds = 90, remainingSeconds = 60)),
                heartRateFlow = flowOf(128),
                onAdd15Sec = { added.set(true) },
                onSubtract15Sec = { subtracted.set(true) },
                onSkipRest = { skipped.set(true) },
                onResume = {}
            )
        }
        val add = button("增加15秒休息")
        val subtract = button("减少15秒休息")
        val skip = button("跳过休息")
        val countdown = checkNotNull(device.findObject(By.text("1:00"))).visibleBounds
        screenshot("rest-actions")
        assertFalse("休息页不得滚动", device.hasObject(By.scrollable(true)))
        assertTrue(subtract.visibleBounds.right <= countdown.left)
        assertTrue(countdown.right <= add.visibleBounds.left)
        assertTrue(kotlin.math.abs(subtract.visibleBounds.centerY() - countdown.centerY()) <= 2)
        assertTrue(kotlin.math.abs(add.visibleBounds.centerY() - countdown.centerY()) <= 2)
        assertTrue("跳过键应在倒计时下方", countdown.bottom < skip.visibleBounds.top)
        val minimumTouchSize = 48 * instrumentation.targetContext.resources.displayMetrics.density
        val ringSafeInset = 12 * instrumentation.targetContext.resources.displayMetrics.density
        assertTrue("减少按钮应在进度环内侧", subtract.visibleBounds.left >= ringSafeInset)
        assertTrue("增加按钮应在进度环内侧", add.visibleBounds.right <= device.displayWidth - ringSafeInset)
        for (action in listOf(subtract, skip, add)) {
            val bounds = action.visibleBounds
            assertTrue(bounds.toString(), bounds.height() >= minimumTouchSize)
            assertTrue(bounds.toString(), bounds.width() >= minimumTouchSize)
            val radius = device.displayWidth / 2f
            val dx = bounds.exactCenterX() - radius
            val dy = bounds.exactCenterY() - radius
            assertTrue("圆形按钮超出圆屏：$bounds",
                kotlin.math.sqrt(dx * dx + dy * dy) + bounds.width() / 2f <= radius)
        }
        screenshot("rest-actions")
        assertTrue(device.wait(Until.hasObject(By.descContains("组间休息")), 5_000))
        assertTrue(device.hasObject(By.descContains("128 bpm")))
        assertTrue(device.hasObject(By.descContains("心率，中档心率")))
        assertTrue(device.hasObject(By.text("1:00")))
        assertFalse(device.hasObject(By.textContains("下一个动作")))
        assertFalse(device.hasObject(By.textContains("下一组 ·")))
        assertFalse(device.hasObject(By.textContains("×")))
        add.click()
        device.waitForIdle(500)
        assertTrue(added.get())
        subtract.click()
        device.waitForIdle(500)
        assertTrue(subtracted.get())
        skip.click()
        device.waitForIdle(500)
        assertTrue("跳过休息触控未生效：${skip.visibleBounds}", skipped.get())
    }

    @Test
    fun restLargeTextKeepsAllThreeActionsReachable() {
        val subtracted = AtomicBoolean()
        show {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.8f)) {
                RestCountdownView(
                    structure = WorkoutStructure(isResting = true),
                    restTimerFlow = flowOf(RestTimerState(isRunning = true, totalSeconds = 90, remainingSeconds = 5)),
                    heartRateFlow = flowOf(128),
                    onAdd15Sec = {},
                    onSubtract15Sec = { subtracted.set(true) },
                    onSkipRest = {},
                    onResume = {}
                )
            }
        }
        assertTrue(device.wait(Until.hasObject(By.descContains("准备下一组")), 5_000))
        screenshot("rest-large-text")
        val subtract = button("减少15秒休息")
        assertFalse("大字号休息页也不得滚动", device.hasObject(By.scrollable(true)))
        val countdown = checkNotNull(device.findObject(By.text("5s"))).visibleBounds
        val minimumTouchSize = 48 * instrumentation.targetContext.resources.displayMetrics.density
        for (label in listOf("减少15秒休息", "增加15秒休息", "跳过休息")) {
            val bounds = button(label).visibleBounds
            assertTrue(bounds.toString(), bounds.width() >= minimumTouchSize && bounds.height() >= minimumTouchSize)
        }
        assertTrue(countdown.bottom <= button("跳过休息").visibleBounds.top)
        assertTrue(subtract.visibleBounds.right <= countdown.left)
        assertTrue(countdown.right <= button("增加15秒休息").visibleBounds.left)
        subtract.click()
        device.waitForIdle()
        assertTrue("大字体按钮点击未生效：${subtract.visibleBounds}", subtracted.get())
        assertTrue(button("跳过休息").isEnabled)
        assertTrue(button("增加15秒休息").isEnabled)
    }

    @Test
    fun restFixedLayoutOmitsNextMovementEvenAfterMovementChange() {
        val movements = plan.movements + plan.movements.single().copy(name = "哑铃飞鸟")
        show {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.8f)) {
            RestCountdownView(
                structure = WorkoutStructure(
                    session = WorkoutSession(
                        sessionId = "ui-next", planId = plan.id, sourceType = plan.sourceType,
                        title = plan.title, dateStr = plan.dateStr, startTimeMillis = 0L,
                        movements = movements, clientRequestId = "ui-next"
                    ),
                    currentMovementIndex = 1, isResting = true
                ),
                restTimerFlow = flowOf(RestTimerState(
                    isRunning = true, totalSeconds = 90, remainingSeconds = 81,
                    completedMovementIndex = 0
                )),
                heartRateFlow = flowOf(null),
                onAdd15Sec = {}, onSubtract15Sec = {}, onSkipRest = {}, onResume = {}
            )
            }
        }
        assertTrue(device.hasObject(By.text("1:21")))
        assertFalse(device.hasObject(By.textContains("下一个动作")))
        assertFalse(device.hasObject(By.scrollable(true)))
        assertTrue(button("增加15秒休息").isEnabled)
        assertTrue(button("减少15秒休息").isEnabled)
        assertTrue(button("跳过休息").isEnabled)
        screenshot("rest-fixed-layout")
    }

    @Test
    fun settingsKeepsVibrationWithoutObsoleteCompletionSound() {
        show {
            SettingsScreen(ApiKeyStore(instrumentation.targetContext), onOpenApiConfig = {}, onDone = {})
        }
        var foundVibration = false
        repeat(5) {
            foundVibration = foundVibration || device.hasObject(By.text("倒计时震动"))
            assertFalse(device.hasObject(By.text("倒计时提示音")))
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4,
                device.displayWidth / 2, device.displayHeight / 3, 20)
        }
        assertTrue("震动设置必须保留", foundVibration)
        screenshot("settings-no-completion-sound")
    }

    @Test
    fun trophyBadgeRendersWithoutErrorInSummaryHeader() {
        show {
            Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                TrophyBadge(modifier = Modifier.size(96.dp), animated = true)
            }
        }
        screenshot("trophy-badge-celebration")
    }

    @Test
    fun reachedEndOffersConfirmationInsteadOfRepeatingSkippedSets() {
        val requestedFinish = AtomicBoolean()
        val finishes = AtomicInteger()
        val session = WorkoutSession(
            sessionId = "ui-end", planId = plan.id, sourceType = plan.sourceType,
            title = plan.title, dateStr = plan.dateStr, startTimeMillis = 0L,
            movements = plan.movements, clientRequestId = "ui-end"
        )
        val structure = mutableStateOf(WorkoutStructure(session = session, unfinishedSets = 4, totalSets = 4))
        show {
            val nav = rememberSwipeDismissableNavController()
            SwipeDismissableNavHost(navController = nav, startDestination = "workout") {
                composable("workout") {
                    ActiveSetView(
                        structure = structure.value,
                        elapsedSecondsFlow = flowOf(30L), heartRateFlow = flowOf(null),
                        onCompleteSet = { error("不可自动完成未完成组") },
                        onSkipMovement = { structure.value = structure.value.copy(hasReachedEnd = true) },
                        onResume = {}, onRequestFinish = {}, onOpenMovements = { nav.navigate("picker") }
                    )
                }
                composable("picker") {
                    MovementPickerOverlay(
                        structure = structure.value,
                        onSelect = {
                            structure.value = structure.value.copy(currentMovementIndex = it, hasReachedEnd = false)
                            nav.popBackStack()
                        },
                        onClose = { nav.popBackStack() }
                    )
                }
            }
            WorkoutFinishDialog(
                structure = structure.value, requested = false,
                onDismiss = { structure.value = structure.value.copy(hasReachedEnd = false) },
                onContinue = {
                    structure.value = structure.value.copy(hasReachedEnd = false)
                    nav.navigate("picker")
                },
                onFinish = {
                    finishes.incrementAndGet()
                    structure.value = structure.value.copy(hasReachedEnd = false)
                }
            )
        }
        button("跳过此动作，保留未完成组").click()
        assertTrue(device.wait(Until.hasObject(By.text("是否结束训练")), 5_000))
        assertFalse(device.hasObject(By.text("还有 4 组未完成，可选择动作继续")))
        assertFalse(device.hasObject(By.desc("结束训练")))
        assertFalse(device.hasObject(By.text("全部组次已完成")))
        assertEquals(0, finishes.get())
        screenshot("workout-direct-end-confirmation")
        button("取消结束，继续训练").click()
        assertTrue(device.wait(Until.hasObject(By.text("切换动作")), 5_000))
        assertFalse(device.hasObject(By.text("是否结束训练")))
        assertEquals(0, finishes.get())
        var movement = checkNotNull(device.wait(Until.findObject(By.text("平板杠铃卧推")), 5_000))
        while (!movement.isClickable) movement = checkNotNull(movement.parent)
        movement.click()
        assertTrue(device.wait(Until.hasObject(By.desc("完成这一组")), 5_000))
        assertFalse("继续训练后不应反复弹出", device.hasObject(By.text("是否结束训练")))
        button("跳过此动作，保留未完成组").click()
        button("确认结束训练").click()
        device.waitForIdle()
        assertEquals(1, finishes.get())
        assertTrue(structure.value.session === session)
        assertTrue(session.movements.flatMap { it.sets }.none { it.done })
        assertEquals(null, session.endTimeMillis)
        show {
            ActiveSetView(
                structure = WorkoutStructure(hasReachedEnd = true),
                elapsedSecondsFlow = flowOf(0L),
                heartRateFlow = flowOf(null),
                onCompleteSet = { error("空计划不可执行组次") },
                onSkipMovement = {},
                onResume = {},
                onRequestFinish = { requestedFinish.set(true) },
                onOpenMovements = {}
            )
        }
        assertTrue(device.hasObject(By.text("此计划暂无训练组")))
        assertTrue(device.hasObject(By.text("可结束训练并查看回顾")))
        assertFalse(device.hasObject(By.textContains("还有 0 组未完成")))
        assertFalse(device.hasObject(By.text("全部组次已完成")))
        button("结束训练").click()
        device.waitForIdle()
        assertTrue(requestedFinish.get())
    }

    @Test
    fun completedWorkoutDoesNotShowIntermediateCompletedScreen() {
        val completed = WorkoutStructure(
            session = WorkoutSession(
                sessionId = "ui-done", planId = plan.id, sourceType = plan.sourceType,
                title = plan.title, dateStr = plan.dateStr, startTimeMillis = 0L,
                movements = plan.movements, clientRequestId = "ui-done"
            ),
            allSetsCompleted = true, hasReachedEnd = true,
            totalSets = 4, completedSets = 4, unfinishedSets = 0
        )
        show {
            ActiveSetView(
                structure = completed,
                elapsedSecondsFlow = flowOf(3665L), heartRateFlow = flowOf(128),
                onCompleteSet = { error("已完成不可重复组次") },
                onSkipMovement = {}, onResume = {},
                onRequestFinish = {}, onOpenMovements = {}
            )
        }
        assertFalse(device.hasObject(By.text("全部组次已完成")))
        assertFalse(device.hasObject(By.desc("结束训练")))
        assertTrue(device.hasObject(By.text("1:01:05")))
        screenshot("workout-over-one-hour")
    }

    @Test
    fun unfinishedDialogUsesSeparatedIconsAndOnlyExplicitCheckFinishes() {
        val shown = mutableStateOf(true)
        val finishes = AtomicInteger()
        val continued = AtomicInteger()
        val dismissed = AtomicInteger()
        show {
            if (shown.value) {
                WorkoutFinishDialog(
                    structure = WorkoutStructure(unfinishedSets = 4, totalSets = 4, hasReachedEnd = true),
                    onDismiss = { dismissed.incrementAndGet(); shown.value = false },
                    onContinue = { continued.incrementAndGet(); shown.value = false },
                    onFinish = { finishes.incrementAndGet(); shown.value = false }
                )
            } else Text("训练仍在")
        }
        assertTrue(device.wait(Until.hasObject(By.text("是否结束训练")), 5_000))
        assertTrue(device.hasObject(By.text("还有 4 组未完成")))
        val cross = button("取消结束，继续训练").visibleBounds
        val check = button("确认结束训练").visibleBounds
        val density = instrumentation.targetContext.resources.displayMetrics.density
        screenshot("workout-continue-dialog")
        assertTrue(cross.width() >= 48 * density && cross.height() >= 48 * density)
        assertTrue(check.width() >= 48 * density && check.height() >= 48 * density)
        assertTrue("左右触控区必须分离", cross.right + 4 * density <= check.left)
        device.pressBack()
        assertTrue(device.wait(Until.hasObject(By.text("训练仍在")), 5_000))
        assertEquals(1, dismissed.get())
        assertEquals(0, finishes.get())
        instrumentation.runOnMainSync { shown.value = true }
        button("取消结束，继续训练").click()
        assertTrue(device.wait(Until.hasObject(By.text("训练仍在")), 5_000))
        assertEquals(1, continued.get())
        assertEquals(0, finishes.get())
        instrumentation.runOnMainSync { shown.value = true }
        button("确认结束训练").click()
        assertTrue(device.wait(Until.hasObject(By.text("训练仍在")), 5_000))
        assertEquals(1, finishes.get())
    }

    @Test
    fun unfinishedDialogLargeTextAndBusyStateKeepSafeActions() {
        val originalScale = device.executeShellCommand("settings get system font_scale").trim()
        try {
        device.executeShellCommand("settings put system font_scale 1.8")
        scenario.recreate()
        scenario.onActivity { activity = it }
        val busy = mutableStateOf(true)
        val finishes = AtomicInteger()
        show {
                WorkoutFinishDialog(
                    structure = WorkoutStructure(unfinishedSets = 12, totalSets = 12, isUpdating = busy.value),
                    onDismiss = {}, onContinue = {}, onFinish = { finishes.incrementAndGet() }
                )
        }
        assertTrue(activity.resources.configuration.fontScale >= 1.7f)
        assertTrue(device.wait(Until.hasObject(By.text("还有 12 组未完成")), 5_000))
        val minimumTouchSize = 48 * instrumentation.targetContext.resources.displayMetrics.density
        for (attempt in 0..4) {
            val action = device.findObject(By.desc("确认结束训练"))
            if (action != null && action.visibleBounds.height() >= minimumTouchSize) break
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4,
                device.displayWidth / 2, device.displayHeight / 3, 30)
        }
        assertFalse(button("确认结束训练").isEnabled)
        assertFalse(button("取消结束，继续训练").isEnabled)
        assertTrue(button("确认结束训练").visibleBounds.height() >= minimumTouchSize)
        assertTrue(button("取消结束，继续训练").visibleBounds.height() >= minimumTouchSize)
        assertEquals(0, finishes.get())
        instrumentation.runOnMainSync { busy.value = false }
        device.waitForIdle()
        instrumentation.uiAutomation.clearCache()
        screenshot("workout-continue-dialog-large-text")
        if (!device.hasObject(By.desc("确认结束训练").enabled(true))) {
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4,
                device.displayWidth / 2, device.displayHeight / 3, 30)
        }
        assertTrue(device.wait(Until.hasObject(By.desc("确认结束训练").enabled(true)), 5_000))
        assertTrue(button("取消结束，继续训练").isEnabled)
        screenshot("workout-continue-dialog-large-text")
        } finally {
            device.executeShellCommand("settings put system font_scale $originalScale")
        }
    }

    @Test
    fun staticTrophyDoesNotAnimateBetweenFrames() {
        assertTrophyStatic(animated = false)
    }

    @Test
    fun trophyHonorsDisabledSystemAnimations() {
        val original = device.executeShellCommand("settings get global animator_duration_scale").trim()
        try {
            device.executeShellCommand("settings put global animator_duration_scale 0")
            scenario.recreate()
            scenario.onActivity { activity = it }
            assertTrophyStatic(animated = true)
        } finally {
            device.executeShellCommand("settings put global animator_duration_scale $original")
        }
    }

    private fun assertTrophyStatic(animated: Boolean) {
        show {
            androidx.compose.foundation.layout.Box(
                modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) {
                TrophyBadge(modifier = androidx.compose.ui.Modifier.size(100.dp), animated = animated)
            }
        }
        SystemClock.sleep(400)
        val file = File(instrumentation.targetContext.getExternalFilesDir(null), "trophy-static.png")
        assertTrue(device.takeScreenshot(file))
        val first = BitmapFactory.decodeFile(file.path)
        SystemClock.sleep(250)
        assertTrue(device.takeScreenshot(file))
        val second = BitmapFactory.decodeFile(file.path)
        // 时间文字可能跨分钟变化，只比较奖章区域。
        val side = (100 * instrumentation.targetContext.resources.displayMetrics.density).toInt()
        val x = (device.displayWidth - side) / 2
        val y = (device.displayHeight - side) / 2
        val crop1 = android.graphics.Bitmap.createBitmap(first, x, y, side, side)
        val crop2 = android.graphics.Bitmap.createBitmap(second, x, y, side, side)
        assertTrue("Ambient/回顾奖章必须静止", crop1.sameAs(crop2))
        crop1.recycle(); crop2.recycle(); first.recycle(); second.recycle()
    }

    @Test
    fun homeEmptyMessageIsCenteredAtBothFontSizes() {
        for (scale in listOf(1f, 1.8f)) {
            show {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                    val spec = androidx.wear.compose.material3.lazy.rememberTransformationSpec()
                    androidx.wear.compose.foundation.lazy.TransformingLazyColumn(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 50.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            EmptySectionCard(Icons.Rounded.Check, "今日暂无已创建训练", spec)
                        }
                    }
                }
            }
            val message = checkNotNull(device.wait(Until.findObject(By.text("今日暂无已创建训练")), 5_000))
            assertTrue("空状态文本应水平居中：${message.visibleBounds}",
                kotlin.math.abs(message.visibleBounds.centerX() - device.displayWidth / 2) <= 3)
            screenshot(if (scale == 1f) "home-empty-centered" else "home-empty-centered-large-text")
        }
    }

    @Test
    fun zeroWorkoutMetricsKeepFourCompleteTracksAndNoChevron() {
        val palette = AtomicReference<androidx.wear.compose.material3.ColorScheme>()
        show {
            val colors = MaterialTheme.colorScheme
            SideEffect { palette.set(colors) }
            ActiveSetView(
                structure = WorkoutStructure(
                    session = WorkoutSession(
                        sessionId = "ui-zero", planId = plan.id, sourceType = plan.sourceType,
                        title = plan.title, dateStr = plan.dateStr, startTimeMillis = 0L,
                        movements = plan.movements, clientRequestId = "ui-zero"
                    ),
                    totalSets = 4, unfinishedSets = 4
                ),
                elapsedSecondsFlow = flowOf(10L), heartRateFlow = flowOf(null),
                caloriesFlow = flowOf(null),
                onCompleteSet = {}, onSkipMovement = {}, onResume = {},
                onRequestFinish = {}, onOpenMovements = {}
            )
        }
        assertTrue(device.hasObject(By.descContains("动作 0/4组")))
        assertTrue(device.hasObject(By.descContains("总计 0/4组")))
        assertTrue(device.hasObject(By.descContains("目标 8次，实际次数未采集")))
        assertTrue(device.hasObject(By.descContains("热量 未获取千卡")))
        assertFalse(device.hasObject(By.desc("向上滑动查看更多操作")))
        screenshot("workout-zero-metrics")
        val bitmap = BitmapFactory.decodeFile(
            File(instrumentation.targetContext.getExternalFilesDir(null), "workout-zero-metrics.png").path)
        val radius = device.displayWidth / 2f - 10f * instrumentation.targetContext.resources.displayMetrics.density
        val expected = palette.get().outlineVariant.toArgb()
        for (degrees in listOf(45, 135, 225, 315)) {
            val angle = Math.toRadians(degrees.toDouble())
            val actual = bitmap.getPixel(
                (device.displayWidth / 2f + radius * kotlin.math.cos(angle)).toInt(),
                (device.displayHeight / 2f + radius * kotlin.math.sin(angle)).toInt())
            for (shift in listOf(0, 8, 16)) {
                assertTrue("第${degrees}°轨道缺失或伪造进度",
                    kotlin.math.abs((actual shr shift and 255) - (expected shr shift and 255)) <= 20)
            }
        }
        bitmap.recycle()
    }

    @Test
    fun finalMovementCanBeSkippedButBusyOperationsAreDisabled() {
        val skipped = AtomicBoolean()
        val palette = AtomicReference<androidx.wear.compose.material3.ColorScheme>()
        val structure = WorkoutStructure(
            session = WorkoutSession(
                sessionId = "ui-skip", planId = plan.id, sourceType = plan.sourceType,
                title = plan.title, dateStr = plan.dateStr, startTimeMillis = 0L,
                movements = plan.movements.map { movement ->
                    movement.copy(sets = movement.sets.mapIndexed { index, set -> set.copy(done = index == 0) })
                }, clientRequestId = "ui-skip"
            ),
            currentSetIndex = 1,
            completedSets = 1,
            totalSets = 4,
            unfinishedSets = 3
        )
        val busy = mutableStateOf(false)
        show {
            val colors = MaterialTheme.colorScheme
            SideEffect { palette.set(colors) }
            ActiveSetView(
                structure = structure.copy(isUpdating = busy.value),
                elapsedSecondsFlow = flowOf(30L),
                heartRateFlow = flowOf(128),
                caloriesFlow = flowOf(0),
                onCompleteSet = {},
                onSkipMovement = { skipped.set(true) },
                onResume = {},
                onRequestFinish = {},
                onOpenMovements = {}
            )
        }
        val complete = button("完成这一组").visibleBounds
        val time = checkNotNull(device.findObject(By.text("00:30"))).visibleBounds
        val originalTarget = checkNotNull(device.findObject(By.textContains("80 kg"))).text
        screenshot("workout-active")
        assertFalse(device.hasObject(By.desc("向上滑动查看更多操作")))
        assertTrue("训练数据不能进入时间区域：$time", time.top >=
            24 * instrumentation.targetContext.resources.displayMetrics.density)
        assertTrue("主操作应无需滚动即可完整显示：$complete",
            complete.bottom < device.displayHeight - 24)
        assertTrue("主操作触控高度不能被裁切：$complete", complete.height() >=
            48 * instrumentation.targetContext.resources.displayMetrics.density)
        val gauge = checkNotNull(device.findObject(By.descContains("心率 128 bpm"))).visibleBounds
        val skipBounds = button("跳过此动作，保留未完成组").visibleBounds
        val listBounds = button("选择其他动作").visibleBounds
        val density = instrumentation.targetContext.resources.displayMetrics.density
        assertTrue("时间与完成键应在同一行", kotlin.math.abs(time.centerY() - complete.centerY()) <= 2 * density)
        assertTrue("跳过、心率、动作入口应在同一行",
            kotlin.math.abs(skipBounds.centerY() - gauge.centerY()) <= 2 * density &&
                kotlin.math.abs(listBounds.centerY() - gauge.centerY()) <= 2 * density)
        for (bounds in listOf(complete, skipBounds, listBounds)) {
            assertTrue("触控区域不应被裁切：$bounds", bounds.width() >= 48 * density && bounds.height() >= 48 * density)
            val radius = device.displayWidth / 2f
            val dx = bounds.exactCenterX() - radius
            val dy = bounds.exactCenterY() - radius
            assertTrue("圆形按钮不应越过圆屏边缘：$bounds",
                kotlin.math.sqrt(dx * dx + dy * dy) + bounds.width() / 2f <= radius)
        }
        val capture = BitmapFactory.decodeFile(
            File(instrumentation.targetContext.getExternalFilesDir(null), "workout-active.png").path)
        val gaugeColor = capture.getPixel(gauge.left + 4, gauge.centerY())
        val radius = device.displayWidth / 2f - 10f * density
        for ((degrees, expected) in listOf(57 to palette.get().primary, 21 to palette.get().outlineVariant)) {
            val angle = Math.toRadians(degrees.toDouble())
            val actual = capture.getPixel(
                (device.displayWidth / 2f + radius * kotlin.math.cos(angle)).toInt(),
                (device.displayHeight / 2f + radius * kotlin.math.sin(angle)).toInt())
            for (shift in listOf(0, 8, 16)) {
                assertTrue("总组数1/4应从底部标签端填充，不能填满",
                    kotlin.math.abs((actual shr shift and 255) - (expected.toArgb() shr shift and 255)) <= 20)
            }
        }
        capture.recycle()
        assertTrue("128bpm 应在40–200刻度上形成有色弧线",
            kotlin.math.abs(android.graphics.Color.red(gaugeColor) - 255) < 25 &&
                kotlin.math.abs(android.graphics.Color.green(gaugeColor) - 183) < 25 &&
                kotlin.math.abs(android.graphics.Color.blue(gaugeColor) - 77) < 25)
        assertTrue(device.hasObject(By.descContains("动作 1/4组")))
        assertTrue(device.hasObject(By.descContains("目标 8次")))
        assertTrue(device.hasObject(By.descContains("热量 0千卡")))
        assertTrue(device.hasObject(By.descContains("总计 1/4组")))
        val skip = button("跳过此动作，保留未完成组")
        assertTrue("跳过按钮应可用：${skip.visibleBounds}", skip.isEnabled)
        screenshot("workout-active-actions")
        skip.click()
        device.waitForIdle()
        assertTrue("跳过按钮点击未生效：${skip.visibleBounds}", skipped.get())
        instrumentation.runOnMainSync { busy.value = true }
        device.waitForIdle()
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4,
            device.displayWidth / 2, device.displayHeight / 2, 10)
        screenshot("workout-prototype-busy")
        instrumentation.uiAutomation.clearCache()
        // 禁用状态在可点击父节点上，图标节点本身仍显示 enabled。
        assertFalse(button("跳过此动作，保留未完成组").isEnabled)
        assertFalse(button("选择其他动作").isEnabled)
        device.swipe(device.displayWidth / 2, device.displayHeight / 3,
            device.displayWidth / 2, device.displayHeight * 3 / 4, 20)
        assertFalse(button("完成这一组").isEnabled)
        assertFalse(device.hasObject(By.textContains("正在保存训练进")))
        assertTrue(device.hasObject(By.text(originalTarget)))
    }

    @Test
    fun workoutPrototypeLargeTextKeepsActionsReachable() {
        val completed = AtomicBoolean()
        val skipped = AtomicBoolean()
        val selected = AtomicBoolean()
        val baseMovement = plan.movements.single()
        val movement = baseMovement.copy(
            name = "上斜哑铃交替弯举（坐姿）",
            sets = baseMovement.sets.map { it.copy(reps = "10") }
        )
        show {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.8f)) {
                ActiveSetView(
                    structure = WorkoutStructure(
                        session = WorkoutSession(
                            sessionId = "ui-prototype-large", planId = plan.id, sourceType = plan.sourceType,
                            title = plan.title, dateStr = plan.dateStr, startTimeMillis = 0L,
                            movements = listOf(movement), clientRequestId = "ui-prototype-large"
                        ),
                        totalSets = 4, unfinishedSets = 4
                    ),
                    elapsedSecondsFlow = flowOf(3661L), heartRateFlow = flowOf(140),
                    caloriesFlow = flowOf(20),
                    onCompleteSet = { completed.set(true) },
                    onSkipMovement = { skipped.set(true) },
                    onOpenMovements = { selected.set(true) },
                    onResume = {}, onRequestFinish = {}
                )
            }
        }
        assertTrue(device.hasObject(By.text(movement.name)))
        assertFalse("大字号只保留动作名，不显示第二行目标", device.hasObject(By.textContains("80 kg")))
        assertTrue(device.hasObject(By.descContains("目标 10次")))
        val minimumTouchSize = 48 * instrumentation.targetContext.resources.displayMetrics.density
        val gauge = checkNotNull(device.findObject(By.descContains("心率 140 bpm"))).visibleBounds
        assertTrue("大字号不能把心率仪表单独放大", gauge.width() <= minimumTouchSize && gauge.height() <= minimumTouchSize)
        val completeBounds = button("完成这一组").visibleBounds
        val timeBounds = checkNotNull(device.findObject(By.text("1:01:01"))).visibleBounds
        assertTrue(kotlin.math.abs(completeBounds.centerY() - timeBounds.centerY()) <= 4)
        screenshot("workout-large-text-prototype-layout")
        for (label in listOf("完成这一组", "跳过此动作，保留未完成组", "选择其他动作")) {
            val action = button(label)
            assertTrue("大字号操作须完整可见：$label ${action.visibleBounds}",
                action.visibleBounds.width() >= minimumTouchSize && action.visibleBounds.height() >= minimumTouchSize)
            if (label != "完成这一组") {
                assertTrue("跳过、心率和列表必须仍在同一行",
                    kotlin.math.abs(action.visibleBounds.centerY() - gauge.centerY()) <= 4)
            }
            action.click()
            device.waitForIdle()
        }
        assertTrue(completed.get())
        assertTrue(skipped.get())
        assertTrue(selected.get())
    }

    @Test
    fun movementPickerConsumesSystemBackAndEdgeSwipeBeforeWorkoutRoute() {
        for (gesture in listOf("back", "swipe")) {
            show {
                key(gesture) {
                    val nav = rememberSwipeDismissableNavController()
                    SwipeDismissableNavHost(navController = nav, startDestination = "home") {
                        composable("home") { Text("首页测试") }
                        composable("workout") {
                            val movementNav = rememberSwipeDismissableNavController()
                            SwipeDismissableNavHost(
                                navController = movementNav,
                                startDestination = "detail"
                            ) {
                                composable("detail") { Text("训练页仍在") }
                                composable("picker") {
                                MovementPickerOverlay(
                                    structure = WorkoutStructure(),
                                    onSelect = {},
                                    onClose = { movementNav.popBackStack() }
                                )
                                }
                            }
                            LaunchedEffect(Unit) { movementNav.navigate("picker") }
                        }
                    }
                    LaunchedEffect(Unit) { nav.navigate("workout") }
                }
            }
            val pickerVisible = device.wait(Until.hasObject(By.text("切换动作")), 5_000)
            screenshot("movement-picker-$gesture")
            assertTrue("$gesture 选择器应可见", pickerVisible)
            if (gesture == "back") {
                device.pressBack()
            } else {
                device.swipe(1, device.displayHeight / 2, device.displayWidth - 1, device.displayHeight / 2, 30)
            }
            assertTrue("$gesture 应仅关闭动作选择器",
                device.wait(Until.hasObject(By.text("训练页仍在")), 5_000))
            assertFalse(device.hasObject(By.text("首页测试")))
            device.pressBack()
            assertTrue("关闭选择器后系统返回应交还外层导航",
                device.wait(Until.hasObject(By.text("首页测试")), 5_000))
        }
    }

    @Test
    fun previewLargeTextKeepsScrollFallbackAndErrorReachable() {
        val error = "未能开始训练，请重试"
        show {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.8f)) {
                PlanPreviewContent(
                    plan = plan,
                    isStarting = false,
                    startError = error,
                    onStartClick = {},
                    onOpenSettings = {},
                    onOpenMovements = {}
                )
            }
        }
        assertTrue(device.wait(Until.hasObject(By.desc("重试开始训练")), 5_000))
        assertTrue(device.hasObject(By.text(plan.title)))
        assertTrue("大字体溢出时保留滚动", device.hasObject(By.scrollable(true)))
        device.swipe(213, 340, 213, 100, 30)
        assertTrue(device.wait(Until.hasObject(By.text(error)), 5_000))
        screenshot("plan-preview-large-text-error")
    }

    @Test
    fun startFailureUsesSafeMessageAndRetryStartsOnce() {
        listOf(
            "android.permission.health.READ_HEART_RATE",
            Manifest.permission.ACTIVITY_RECOGNITION,
            Manifest.permission.POST_NOTIFICATIONS
        ).forEach {
            instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, it)
        }
        val attempts = AtomicInteger()
        val navigations = AtomicInteger()
        val navigated = CountDownLatch(1)
        val reason = "private diagnostic: token=secret /data/user/0/internal"
        show {
            PlanPreviewStartContent(
                plan = plan,
                onStartWorkout = {
                    if (attempts.incrementAndGet() == 1) throw IllegalStateException(reason)
                },
                onWorkoutStarted = {
                    navigations.incrementAndGet()
                    navigated.countDown()
                },
                onOpenSettings = {},
                onOpenMovements = {}
            )
        }
        button("开始训练").click()
        val errorVisible = device.wait(Until.hasObject(By.textContains("未能开始训练")), 5_000)
        screenshot("plan-preview-start-failure")
        assertTrue("失败卡片应显示；attempts=${attempts.get()} package=${device.currentPackageName} " +
            "display=${device.displayWidth}x${device.displayHeight} focus=${activity.hasWindowFocus()}", errorVisible)
        assertTrue(device.hasObject(By.textContains("训练暂时无法开始，请重试")))
        assertFalse(device.hasObject(By.textContains(reason)))
        assertEquals(0, navigations.get())
        button("重试开始训练").click()
        assertTrue(navigated.await(5, TimeUnit.SECONDS))
        assertEquals(2, attempts.get())
        assertEquals(1, navigations.get())
    }

    @Test
    fun securityFailureShowsPermissionAdviceWithoutRawDetails() {
        listOf(
            "android.permission.health.READ_HEART_RATE",
            Manifest.permission.ACTIVITY_RECOGNITION,
            Manifest.permission.POST_NOTIFICATIONS
        ).forEach {
            instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, it)
        }
        val privateReason = "uid=1234 token=secret internal permission diagnostic"
        show {
            PlanPreviewStartContent(
                plan = plan,
                onStartWorkout = { throw SecurityException(privateReason) },
                onWorkoutStarted = { error("权限失败不能导航") },
                onOpenSettings = {},
                onOpenMovements = {}
            )
        }
        button("开始训练").click()
        assertTrue(device.wait(Until.hasObject(By.textContains("训练所需权限未就绪")), 5_000))
        assertFalse(device.hasObject(By.textContains(privateReason)))
        assertTrue(device.hasObject(By.desc("重试开始训练")))
        screenshot("plan-preview-permission-failure")
    }

    @Test
    fun loadingOnlyRunsDuringRealStartAndBlocksRepeatedTap() {
        listOf(
            "android.permission.health.READ_HEART_RATE",
            Manifest.permission.ACTIVITY_RECOGNITION,
            Manifest.permission.POST_NOTIFICATIONS
        ).forEach {
            instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, it)
        }
        val release = CompletableDeferred<Unit>()
        val attempts = AtomicInteger()
        val finished = mutableStateOf(false)
        val navigated = CountDownLatch(1)
        show {
            if (finished.value) {
                Text("训练已启动")
            } else {
                PlanPreviewStartContent(
                    plan = plan,
                    onStartWorkout = {
                        attempts.incrementAndGet()
                        release.await()
                    },
                    onWorkoutStarted = {
                        finished.value = true
                        navigated.countDown()
                    },
                    onOpenSettings = {},
                    onOpenMovements = {}
                )
            }
        }
        assertFalse(device.hasObject(By.desc("正在开始训练")))
        val bounds = button("开始训练").visibleBounds
        button("开始训练").click()
        assertTrue(device.wait(Until.hasObject(By.desc("正在开始训练")), 5_000))
        device.click(bounds.centerX(), bounds.centerY())
        assertEquals(1, attempts.get())
        device.pressBack()
        assertTrue("提交期间返回不得中断启动",
            device.wait(Until.hasObject(By.desc("正在开始训练")), 5_000))
        screenshot("plan-preview-loading")
        release.complete(Unit)
        assertTrue(navigated.await(5, TimeUnit.SECONDS))
        assertTrue(device.wait(Until.hasObject(By.text("训练已启动")), 5_000))
        assertFalse(device.hasObject(By.desc("正在开始训练")))
    }
}
