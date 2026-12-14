# 训记 Wear OS 6 手表版 (`XunjiWear`)

专为 **Wear OS 6+ (API 36)** 圆形表盘打造的独立训记客户端，采用 **Material 3 Expressive (MD3E)** 设计语言与跟随表盘的动态色彩主题，直连训记官方 Open API，支持本地离线持久化、组间倒计时提醒、息屏常亮（Ambient Mode）与心率/热量监测汇总。

## 功能特性

- **MD3E + 动态色彩**：基于 `androidx.wear.compose:compose-material3`（`AppScaffold`、`ScreenScaffold`、`TransformingLazyColumn`、`EdgeButton`、`MotionScheme.expressive()` 与 `dynamicColorScheme`）。
- **计划来源**：自动同步并本地缓存「今日已创建的训练」和「Agent 模版」文件夹（支持普通组、热身组与超级组）。
- **极简训练交互**：专注跟练——仅支持逐组勾选完成与切换动作（不在手表端新建动作或微调重量/次数，不展示动作示范图）。
- **组间倒计时与后台保活**：
  - 自动读取动作预设休息秒数（`restTime` / `warn_restTime`），倒计时最后 3 秒触感提示，归零触发强震动 + 提示音。
  - 绑定 `WorkoutForegroundService`（`FOREGROUND_SERVICE_TYPE_HEALTH`）与 `OngoingActivity`，切回表盘或息屏不断流。
  - 支持 **Ambient Mode** 低功耗常亮视图与防烧屏像素微移。
- **心率与热量汇总**：接入 Wear Health Services `ExerciseClient`（`STRENGTH_TRAINING`），训练结束页展示总时长、平均/最高心率与预估消耗热量（仅手表本地汇总展示，不写回训记）。
- **离线优先与可靠同步**：训练进度实时写入 Room 数据库；训练结束后由 WorkManager 在有网时按官方 45s 限频规范写回 `api_upsert_trains_for_llm_v2`。

## 本地开发环境准备（Windows）

1. 安装最新版 **Android Studio**（内置适配的 JDK 17+）。
2. 在 **SDK Manager** 中安装：
   - **SDK Platforms**：`Android 16.0 (API 36)` + `Wear OS 6 System Image (x86_64)`
   - **SDK Tools**：`Android SDK Build-Tools 36.x`、`Android SDK Platform-Tools`、`Android Emulator`
3. 在 **Device Manager** 中创建一台 **Wear OS Large Round**（API 36）圆形模拟器。

## 配置训记 API Key

- **方式一（手表端配置）**：启动应用后点击底部设置按钮，通过手表键盘或手机端远程输入分别填入训练数据 Key（`xjllm_...`）与 Agent 模版 Key（`xjtpl_...`），Key 通过 Android Keystore AES-256-GCM 加密保存。
- **方式二（Debug 开发快捷配置）**：在项目根目录的 `local.properties`（已在 `.gitignore` 忽略，切勿提交）中追加：
  ```properties
  xunji.train.apiKey=你的xjllm开头的Key
  xunji.template.apiKey=你的xjtpl开头的Key
  ```
  Debug 包首次启动会自动加密导入，Release 包构建时自动清空该配置。

## 运行测试

在 Android Studio 终端或配置好 JDK/SDK 后执行：
```bash
./gradlew testDebugUnitTest
```
