# AGENTS.md

写给在本仓库工作的开发者 / AI Agent：**改代码后稳定构建、跑全量单测、用模拟器（或真机）验证，再交付**。

## 1. 项目速览

- 纯离线 Android 3D 美式八球：Kotlin + Jetpack Compose + OpenGL ES 3.0；包名 `com.hfq.poolball`。
- 版本 `versionCode = 1` / `versionName = 1.0`；`minSdk 24`、`targetSdk 35`、`compileSdk 35`；单 Activity 竖屏（`sensorPortrait`）。
- 入口 `com.hfq.poolball/.MainActivity`。无网络权限；音效为本地 WAV；无第三方 3D/物理库。

核心不变量：

1. **物理与渲染/规则解耦**：`physics/` 只做刚体、摩擦、旋转、碰撞、落袋；`game/` 只读物理事件做规则；任何规则不得反向修改物理速度。
2. **物理不能穿模/出界**：开球与任意击球后所有活动球在库边内、两两不重叠；球心进入袋口捕获圆立即落袋，不允许“先弹库再进袋”。
3. **真实旋转**：高低杆改变碰球后母球跟进/回缩，左右塞改变撞库反弹角并在碰球时产生投掷；滚动球的四元数姿态由真实角速度积分得到，渲染不得额外伪造旋转。
4. **存档安全**：`saved_game_v1` 新增字段必须带默认值；出杆前先落盘稳定局面，球滚动中杀进程重开回到击球前；AI 回合恢复后重新规划并可正常出杆；主动离桌/结算后清档。
5. **规则正确**：开球 8 号落袋重摆不判负；开球后球台保持开放；提前 8 号 / 8 号与最后一球同杆 / 犯规时 8 号均判负；自由球对手全台放置；自由练习不换人、不计生涯。
6. **AI 三档有梯度**：轻松不推演且带误差；标准推演候选；高手多杆法/力度重试并评估下一杆机会；空位/被斯诺克时必须给出可执行的合法方案。
7. **全中文/英文文案走资源**：新增用户可见文本必须同时加 `values/strings.xml`（英文）与 `values-zh/strings.xml`（中文）；`R.string` 引用必须存在，占位符两语言一致（`ResourcesTest` 会检查）。
8. **GL 只读快照**：Compose/ViewModel 通过 `PoolSnapshot` 向 GL 线程传不可变帧快照；不要在 GL 线程访问 Compose/ViewModel 状态。

## 2. 环境与路径

```bash
export JAVA_HOME=~/tools/jdk17
export ANDROID_HOME=~/Android/Sdk
export GRADLE=~/tools/gradle-8.9/bin/gradle
export BUILD_TOOLS=$ANDROID_HOME/build-tools/35.0.0
```

项目**没有** `gradlew` wrapper，使用本机 Gradle 8.9；`local.properties` 已被忽略，不要提交。模拟器 AVD（例如 `holdem_avd`）已安装在本机，`adb` 在 `$ANDROID_HOME/platform-tools/adb`。

## 3. 构建与测试

```bash
# 1) 全量单元测试（当前 55 个，全绿）
$GRADLE -p . testDebugUnitTest --console=plain

# 只跑一类
$GRADLE -p . testDebugUnitTest --tests "com.hfq.poolball.physics.PoolPhysicsTest" --console=plain
$GRADLE -p . testDebugUnitTest --tests "com.hfq.poolball.game.PoolMatchTest" --console=plain
$GRADLE -p . testDebugUnitTest --tests "com.hfq.poolball.ai.PoolAiTest" --console=plain

# 2) Debug APK
JAVA_HOME=$JAVA_HOME ANDROID_HOME=$ANDROID_HOME $GRADLE -p . assembleDebug --console=plain

# 3) Release APK
JAVA_HOME=$JAVA_HOME ANDROID_HOME=$ANDROID_HOME $GRADLE -p . assembleRelease --console=plain
cd app/build/outputs/apk/release
$BUILD_TOOLS/zipalign -f -p 4 app-release-unsigned.apk app-release-aligned.apk
$BUILD_TOOLS/apksigner sign --ks ~/.android/debug.keystore --ks-key-alias androiddebugkey \
  --ks-pass pass:android --key-pass pass:android --out PoolBall-1.0.apk app-release-aligned.apk
$BUILD_TOOLS/apksigner verify --verbose PoolBall-1.0.apk | head -3
```

预期：`Verified using v1 scheme (JAR signing): false`、`Verified using v2 scheme (APK Signature Scheme v2): true`。

注意：**不要** `gradle ... | tail` 吞退出码后继续签名/安装；构建失败不得安装旧包。

## 4. 模拟器验证（必做）

```bash
$ANDROID_HOME/emulator/emulator -avd holdem_avd -no-snapshot -no-audio -no-window \
  -gpu swiftshader_indirect -partition-size 2048 > /tmp/pool_emu.log 2>&1 &
$ADB wait-for-device   # 轮询 sys.boot_completed=1
$ADB install -r -g app/build/outputs/apk/debug/app-debug.apk
$ADB shell am start -n com.hfq.poolball/.MainActivity
```

- 该模拟器使用 SwiftShader 软件渲染，首次进入 3D 球台会有约 3 秒首帧（已用「正在摆放球台…」占位）；**等待首帧后再截图/点击**，不要误判为黑屏/卡死。语言切换重建 Activity 同理。
- 坐标不要硬编码：用 `uiautomator dump` + 文本/`content-desc` 定位。本仓库实测过用 `uiautomator` 读取 bounds 再 `input tap/swipe` 操作首页、菜单、设置、力度条、旋转盘、确认放置、击球与自由球拖动。
- Debug 包支持广播自动化钩子（release 不注册，见 `MainActivity.kt`）：
  - `com.hfq.poolball.DEBUG_START`（`--ez practice false --es difficulty HARD`）
  - `com.hfq.poolball.DEBUG_PLACE`（`--ef x -0.72 --ef z 0.0`）
  - `com.hfq.poolball.DEBUG_SHOOT`（`--ed angle 0 --ef power 0.95 --ef side 0 --ef top 0.1`）
  - `com.hfq.poolball.DEBUG_LEAVE`
- 详细验收项与实测记录见 [`docs/testing.md`](docs/testing.md)。

## 5. 改动物理/AI/渲染时的注意事项

- 改物理常数后必须全量单测，并额外检查：滑动→滚动 5/7 速度、高/低杆方向、右/左塞投掷方向与撞库偏转符号、开球散球且不穿模不出界、落袋捕获。
- 改 `PoolSpec` 尺寸/袋口位置后同步检查：`PoolMeshes.rails()/cushions()` 视觉与物理边界、`PoolTextures.feltBitmap()` 开球线/置球点/袋口暗晕、`PoolRenderer.drawPocketsAndSights()`、AI 放球有效性与所有测试。
- 改 AI 后必须跑 `PoolAiTest` 的自对弈回归（含标准/高手多随机种子），确认杆数、胜负与耗时正常。
- 改渲染后必须在模拟器截图检查：首页、放置母球、瞄准辅助线（合法/非法变红）、出杆动画（球杆贴库/越框不穿模）、俯视/斜视自由视角、旋转盘按住放大镜、对手回合横幅、结算页、设置弹窗；并核对 `logcat` 无 `FATAL EXCEPTION`、无 GL 编译/链接错误。
- 相机拖动手感：向右拖动 = 画面向右旋转（yaw 增大），双指与单指惯性旋转符号必须一致；改手势后需实测方向。
- 当前环境 `picocli` 等无关；不要引入新依赖，除非确认本机 Gradle 缓存/网络可解析且确有需要。

## 6. Git 约定

- 提交信息用中文，一句话说明改动（参考同级 `../texas-holdem` 仓库习惯）。
- 提交前：`git status --short`，确认不包含 `local.properties`、`build/`、`.gradle/`、`.kotlin/`、APK、截图临时文件；全量单测通过；release 包验证通过。
- 不提交 `docs/screenshots` 之外的临时截图；仓库内保留精修 JPG 截图用于 README。

## 7. 完成定义（DoD）

- [ ] `testDebugUnitTest` 全绿（55 个）
- [ ] `assembleDebug` / `assembleRelease` 成功；release 对齐、v2 签名并 `apksigner verify` 通过
- [ ] 模拟器/真机安装 Debug 或 Release 包，首页 → 人机对战 → 放球 → 瞄准/旋转/力度 → 击球 → AI 回合 → 结算/再来一局 全流程通过
- [ ] 自由球拖动 + 确认放置、规则/设置/对局记录/离开确认弹窗、语言切换、视角旋转与复位均验证
- [ ] 杀进程恢复：瞄准阶段、AI 思考阶段、球滚动中（回退到击球前）均验证；离桌/结算清档
- [ ] `logcat` 无 `FATAL EXCEPTION` / ANR / GL 错误
- [ ] 文档（README、docs、AGENTS、i18n）与实际参数/测试数一致；已中文提交
- [ ] 发布 APK 复制到 `smb://192.168.0.110/home1/Software/Android/`（如交付环境要求）
