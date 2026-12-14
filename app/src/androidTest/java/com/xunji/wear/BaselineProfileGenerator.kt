package com.xunji.wear

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 采样训记手表端的真实关键路径，生成 app 自有 baseline profile：
 * 冷启动 → 首页列表首帧 → 上下滚动 → 开始训练页 → 训练页 → 组间休息 → 控制页。
 *
 * 运行方式（会把 benchmark 变体装到手表上并采集）：
 * ```
 * ./gradlew :app:connectedBenchmarkAndroidTest
 * ```
 * 产物在 `app/build/outputs/androidTest-results/...` 附近，把生成的 `baseline-prof.txt`
 * 拷到 `app/src/main/baseline-prof.txt` 即可随 release 一起打包。
 *
 * 说明：坐标基于 Pixel Watch 4（426×426 / 320dpi）的真实布局；换设备或改版后需要同步调整。
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generate() = baselineProfileRule.collect(
        packageName = "com.xunji.wear"
    ) {
        pressHome()
        startActivityAndWait()
        device.waitForIdle()

        // 首页：等首帧与计划列表解码完成
        Thread.sleep(2_000)
        device.waitForIdle()

        // 列表滚动（TransformingLazyColumn 的变换与卡片组合）
        repeat(2) {
            device.swipe(213, 340, 213, 120, 12)
            device.waitForIdle()
            device.swipe(213, 120, 213, 340, 12)
            device.waitForIdle()
        }

        // 打开计划 → 开始训练页
        device.swipe(213, 350, 213, 120, 20)
        device.waitForIdle()
        device.click(213, 250)
        Thread.sleep(1_500)
        device.waitForIdle()

        // 开始训练 → 训练页
        device.click(213, 125)
        Thread.sleep(2_500)
        device.waitForIdle()

        // 完成本组 → 组间休息倒计时（自绘仪表/弧线路径）
        device.click(213, 340)
        Thread.sleep(3_000)
        device.waitForIdle()

        // 跳过休息 → 回到训练页
        device.click(300, 330)
        Thread.sleep(1_000)
        device.waitForIdle()

        // 滑动到控制页
        device.swipe(350, 213, 80, 213, 12)
        Thread.sleep(1_500)
        device.waitForIdle()
    }
}
