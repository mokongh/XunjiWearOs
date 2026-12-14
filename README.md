<div align="center">

<img src="assets/cover.png" alt="训记 Wear OS 手表版封面预览" width="100%" />

# 训记 Wear OS 手表版（非官方）

专为 **Wear OS 6+（API 36 / targetSdk 37）** 圆形表盘打造的独立训记客户端。  
采用 **Material 3 Expressive (MD3E)** 设计语言与跟随表盘的动态色彩主题，直连训记官方 Open API，支持本地离线持久化、组间倒计时提醒、息屏常亮（Ambient Mode）、心率/热量监测汇总与 Wear OS 功能块（Tile）。

![Wear OS](https://img.shields.io/badge/Wear%20OS-6%2B%20(API%2036--37)-4285F4?logo=wearos&logoColor=white)
![Material 3 Expressive](https://img.shields.io/badge/UI-Material%203%20Expressive-8AB4F8?logo=materialdesign&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Standalone](https://img.shields.io/badge/Wear%20App-Standalone-34A853)

</div>

---

## 界面预览

| 首页 · 今日训练 | 计划预览 · MD3E 启动 | 训练中 · 仪表盘 |
| :---: | :---: | :---: |
| <img src="assets/screenshot-home.png" alt="首页" width="180" /> | <img src="assets/screenshot-preview.png" alt="计划预览" width="180" /> | <img src="assets/screenshot-workout.png" alt="训练中" width="180" /> |
| 同步展示今日训练进度与 Agent 模版库 | 极简一键开练、快捷设置与动作清单预览 | 对角对称边缘进度弧、实时心率与一键打卡 |

| 组间休息 · 倒计时 | 训练完成 · 数据回顾 | Wear OS 功能块（Tile） |
| :---: | :---: | :---: |
| <img src="assets/screenshot-rest.png" alt="组间休息" width="180" /> | <img src="assets/screenshot-summary.png" alt="训练总结" width="180" /> | <img src="assets/screenshot-tile.png" alt="Wear OS 功能块" width="180" /> |
| 全屏圆环倒计时、顶部心率与 ±15s 快捷调节 | 总时长、完成组数、平均/最高心率与热量汇总 | 表盘滑屏直达常用模版，训练中自动切换恢复入口 |

---

## 功能特性

- **MD3E + 动态色彩**：基于 `androidx.wear.compose:compose-material3`（`AppScaffold`、`ScreenScaffold`、`TransformingLazyColumn`、`EdgeButton`、`MotionScheme.expressive()` 与 `dynamicColorScheme`），自动跟随系统表盘动态取色。
- **Wear OS 功能块（ProtoLayout Tile）**：内置基于 ProtoLayout Material 3 Expressive 的全屏圆屏功能块（`XunjiWorkoutTileService`），表盘右滑即可一键启动常用训练模版；训练进行中自动切换为「恢复训练」卡片。
- **计划来源与缓存**：自动同步并本地缓存「今日已创建的训练」和「Agent 模版」文件夹，支持普通组、热身组与超级组。
- **极简专注跟练交互**：
  - 训练中页采用对角对称边缘进度弧（组数进度、热量消耗、动作/次数与总进度），配合中心计时器与底部心率区间仪表盘。
  - 专注跟练——支持逐组一键勾选完成、跳过动作与查看动作清单（不在手表端新建动作或修改重量/次数，不展示动作示范图）。
- **组间倒计时与后台保活**：
  - 自动读取动作预设休息秒数（`restTime` / `warn_restTime`）或设置中的默认休息时长，支持 `-15s` / `+15s` 微调与提前跳过，倒计时结束触发震动提醒。
  - 绑定 `WorkoutForegroundService`（`FOREGROUND_SERVICE_TYPE_HEALTH`）与 `OngoingActivity`，切回表盘或息屏不断流。
  - 支持 **Ambient Mode** 低功耗常亮视图与防烧屏像素微移。
- **心率与热量汇总**：接入 Wear Health Services `ExerciseClient`（`STRENGTH_TRAINING`），训练中实时展示心率区间，训练结束页汇总总时长、完成组数、平均/最高心率与预估消耗热量（支持在设置中自定义结束页称呼；心率/热量仅手表本地展示，不写回训记）。
- **离线优先与可靠同步**：训练进度实时写入 Room 数据库；训练结束后由 WorkManager 在有网时按官方 45s 限频规范写回 `api_upsert_trains_for_llm_v2`。
- **性能与启动优化**：内置 Baseline Profile 生成与 `profileinstaller`，针对圆形手表实机做启动与过渡动画优化。

---

## 技术栈与项目结构

| 类别 | 技术选型 |
| :--- | :--- |
| **UI 框架** | Jetpack Compose for Wear OS、Wear Compose Material 3 (`1.6.0`)、`androidx.graphics:graphics-shapes` |
| **功能块 (Tile)** | Wear Tiles (`1.6.2`)、ProtoLayout Material 3 (`1.4.2`) |
| **健康与后台** | Wear Health Services (`ExerciseClient`)、Wear Ongoing Activity、Foreground Service (`health`) |
| **数据与网络** | Room (`2.8.5`)、DataStore Preferences、WorkManager、Retrofit 3 + OkHttp 5 + Kotlinx Serialization |
| **安全加密** | Android Keystore AES-256-GCM 加密存储 API Key |

```text
app/src/main/java/com/xunji/wear/
├── core/          # 主题配色 (MD3E / 心率区间)、震动反馈、Keystore 加密存储
├── data/          # Room 本地库、训记 Open API 接口与映射、WorkManager 离线同步
├── service/       # WorkoutSessionController、前台健康服务、HealthMetricsManager
├── tile/          # Material 3 Expressive ProtoLayout 功能块 (XunjiWorkoutTileService)
└── ui/            # 首页、计划预览与动作清单、训练中/组间休息、训练总结、设置与导航
```

---

## 本地开发环境准备（Windows）

1. 安装最新版 **Android Studio**（内置适配的 JDK 17+）。
2. 在 **SDK Manager** 中安装：
   - **SDK Platforms**：`Android 16.0 (API 36)` / `API 37`（与 `compileSdk = 37` 保持一致）以及 `Wear OS 6 System Image (x86_64)`
   - **SDK Tools**：`Android SDK Build-Tools`、`Android SDK Platform-Tools`、`Android Emulator`
3. 在 **Device Manager** 中创建一台 **Wear OS Large Round**（API 36+）圆形模拟器，或通过无线调试连接 Wear OS 6+ 实机。

---

## 配置训记 API Key

- **方式一（手表端配置）**：启动应用后点击设置按钮，进入 API 配置页，通过手表键盘或手机端远程输入（RemoteInput）分别填入训练数据 Key（`xjllm_...`）与 Agent 模版 Key（`xjtpl_...`），Key 将通过 Android Keystore AES-256-GCM 加密保存在本地。
- **方式二（Debug 开发快捷配置）**：在项目根目录的 `local.properties`（已在 `.gitignore` 忽略，切勿提交）中追加：
  ```properties
  xunji.train.apiKey=你的xjllm开头的Key
  xunji.template.apiKey=你的xjtpl开头的Key
  ```
  Debug 包首次启动会自动加密导入，Release 包构建时自动清空该配置。

---

## 构建与测试

在 Android Studio 终端或配置好 JDK/SDK 后执行：

```bash
# 运行单元测试
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug
```

---

## 免责声明

本项目为个人开发的非官方 Wear OS 第三方客户端，基于训记官方 Open API 构建，与「训记」官方无任何隶属或合作关系。
