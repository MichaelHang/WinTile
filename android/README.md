# WinTile 安卓原生版（杭州麻将）

Kotlin + Jetpack Compose 全原生重写的杭州麻将单机游戏（1 人 + 3 AI），锁定横屏，适配手机小屏。

网页版（React + TypeScript）位于仓库根目录；本目录是独立的安卓工程，游戏引擎按网页版逐行移植并以移植测试保证规则一致。

## 用 Android Studio 打开

1. Android Studio → **Open** → 选择 `D:\Code\WinTile\android` 目录（不是仓库根目录）
2. 首次同步会自动下载 Gradle 9.9.3 与依赖（wrapper 已指向腾讯镜像，国内速度较快）
3. `local.properties` 已指向本机 SDK（`D:/Android/SDK`），换机器时 Android Studio 会自动生成

## 构建与运行

- **命令行**：`./gradlew assembleDebug`（或 `./gradlew installDebug` 装到已连接设备）
- **产物**：`app/build/outputs/apk/debug/wintile-debug.apk`
- **JDK**：无需另装，`gradle.properties` 已指向 Android Studio 自带 JBR（`D:/Android/Android Studio/jbr`）

## 模块结构

```
android/
├─ core/      纯 Kotlin 游戏引擎（胡牌/算台/AI/状态机），无 Android 依赖
│  └─ src/test/  从网页版 vitest 移植的 34 个规则测试（gradlew :core:test）
└─ wintile/   安卓应用（目录名仍为 app/，Gradle 模块显示名为 :wintile）
   ├─ game/   GameViewModel（游戏主循环协程驱动）、AudioEngine（AudioTrack 合成音效）
   ├─ data/   Room 五张表：settings / game_save / game_records / leaderboard / game_snapshot
   └─ ui/     Compose 界面（横屏双栏开始页、牌桌、结算、战绩）
```

## 特色功能（相对网页版）

- **完整牌局快照**：每个动作落定与退到后台时把整局 GameState 存入 Room（`game_snapshot` 表），
  App 被杀进程后重新进入可从"继续游戏"中断处续打，而不是重开本轮
- **沉浸式横屏**：隐藏系统栏、刘海屏短边兼容、游戏中屏幕常亮
- 长按牌直接打出（开发中）；战绩/排行榜持久化到本地数据库，卸载即清空

## 版本要求

- minSdk 26（Android 8.0）/ targetSdk 37 / compileSdk 37.2
- AGP 9.5.3 · Kotlin 2.4.21 · Compose BOM 2026.11.01 · Room 2.8.5 · KSP 2.3.14
