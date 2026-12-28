# 3D 桌球（Pool Ball）

一款纯离线 Android 3D 美式八球游戏：真实刚体物理（滑动/滚动摩擦、高杆/低杆/左右塞、球间摩擦投掷、库边旋转力矩、落袋）、OpenGL ES 3.0 写实球厅场景、可推演的三档 AI、完整八球规则与自由练习、生涯战绩、断点续玩与中英双语。

包名：`com.hfq.poolball` · `minSdk 24` / `targetSdk 35` · `versionName 1.0`

<p align="center">
  <img src="docs/screenshots/home.jpg" width="240" alt="首页">
  <img src="docs/screenshots/aim.jpg" width="240" alt="瞄准与辅助线">
  <img src="docs/screenshots/orbit.jpg" width="240" alt="自由视角特写">
</p>
<p align="center">
  <img src="docs/screenshots/ai_turn.jpg" width="240" alt="对手思考与球组">
  <img src="docs/screenshots/game_over.jpg" width="240" alt="结算">
  <img src="docs/screenshots/settings.jpg" width="240" alt="设置">
</p>
<p align="center">
  <img src="docs/screenshots/first_person.jpg" width="240" alt="第一人称视角">
  <img src="docs/screenshots/spin_loupe.jpg" width="240" alt="旋转盘放大镜">
</p>

## 功能

- **真实物理引擎**（纯 Kotlin，固定 480Hz 子步，独立于渲染与规则）：
  - 刚体平动 + 三维角速度 + 四元数姿态；滑动摩擦把滑动转为纯滚动（中杆碰后保留 5/7 速度），随后进入滚动阻力阶段。
  - **杆法旋转**：高杆（跟进）、低杆（回缩）、左右塞（撞库偏转 + 碰球投掷），偏心距超过 0.52R 自动限制；母球滚动与号码/红点旋转完全由物理角速度驱动。
  - **球-球碰撞**：法向恢复系数 0.94；切向摩擦冲量产生真实的“投掷”和侧旋传递；位置修正避免穿模。
  - **库边碰撞**：接触点高于球心（0.22R）产生旋转力矩；侧旋经切向摩擦改变反弹角，高低杆影响撞库后的滚动状态；开球/走位/翻袋均由同一物理计算。
  - **落袋**：袋口捕获圆位于库边鼻线；球进入袋口后先按重力/水平速度在袋兜内真实下落、碰袋壁和袋底反弹，完全沉到台面以下（`y <= -BALL_R`）才判定落袋；开球 8 号落袋重摆。
  - 详见 [`docs/physics.md`](docs/physics.md)。
- **OpenGL ES 3.0 写实 3D 球台**（无第三方 3D 引擎）：
  - 黑胡桃木球台：深巧克力/咖啡色底、细直黑胡桃木纹与可见棕眼、半哑光清漆反光；圆角牛鼻线脚顶轨、倒角裙板/桌腿柱头柱脚；库边与台呢使用同一套深绿绒布贴图/织纹法线/掠射绒光；角袋/中袋用片元遮罩在木框、台呢、底板上真实切出圆角半圆缺口（木面与切口纵面之间加木纹圆弧倒角，铁路内侧壁用原木纹、袋内为较亮的深色菱形网篮纹理，不是黑贴片）——木框与台呢保持原纹理，袋口无独立皮革环；库边截面鼻端/后沿及袋口斜切端均做圆角过渡；珍珠贝菱形瞄点、蓝色巧粉。
  - **木头凹凸纹理**：为胡桃木（顶轨/裙板/桌腿/底板）与枫木球杆生成同源法线贴图（细丝理 + 导管浅槽），shader 以 `dFdx/dFdy` 构造 TBN 做切线空间法线映射，清漆高光随木纹起伏。
  - 三点低垂暖色顶灯 + 冷色补光 + 半球环境光 + 菲涅尔/金属/清漆高光 + 程序化球厅环境反射 + 远处雾化 + 镜头暗角。
  - 2048 级程序化贴图：台呢织纹/库边阴影/袋口暗晕/巧粉痕、深色胡桃木、宽板地板、东方地毯、缝线皮革、枫木球杆、16 张球面号码贴图。
  - 高细分球体（64×44，768×384 球面贴图）使用**独立线性空间 PBR 球体着色器**：三盏暖色顶灯按 5 个虚拟发光点近似长条面光源，产生带热核与柔边的真实灯罩倒影；程序化 360° 球厅环境反射贴图（天花板三盏长条吊灯、两侧暖色壁灯、天花梁剪影、下方绿色台呢倒影）；物理 Fresnel 反射、ACES 电影影调映射 + gamma、底接触 AO 与邻近球接触 AO；母球单独白平衡避免暖光下发黄/发灰。
  - **真实台呢（绒布）**：台呢与库边同为深祖母绿绒布——同一套底色/细密经纬织纹/短绒纤维贴图、同一密度微织纹法线（台呢 16×8、库边按世界米 8×8 平铺）与同强度掠射角绒光（velvet sheen）；近看有布面绒感，远看有柔和光池。
  - **完整投影系统**：每颗球在台呢上投下三层阴影（紧贴球底的接触核心 + 柔和环境晕 + 按三盏顶灯加权方向拉长的投影）；球杆按杆身高度与灯光位置向远离灯的方向投影（杆尾更远、多层柔边，裁剪在台面内）；整张球台投在地毯/地板上的圆角矩形 SDF 半影大阴影、桌腿脚垫接触阴影与极宽环境遮蔽。
  - 落袋下沉动画；球杆监视/出杆/收杆动画（杆尾随贴库情况自适应抬高 5.5°~58°，越过木框不再穿模）。
  - **第一人称 / 第三人称切换**：顶部 `1P/3P` 按钮点击切换；第一人称机位在母球后方、视线水平投影与球杆方向完全一致，瞄准滑动时镜头与球杆同步转动，击球后冻结在击球站位观看球路。第三人称旋转中心随母球位置微调（90% 靠拢），但母球/球滚动期间镜头完全冻结，等球停稳后再用约 0.56 秒平滑移动到新的母球位置，不会追着滚动的球晃动。
  - **相对滑动瞄准**：单指在屏幕任意处滑动按水平位移相对旋转球杆（整屏宽约 150°），不再使用触点绝对定位；双指旋转（画面跟随手指方向）与捏合缩放，双击/按钮复位视角；MSAA 4x。
  - 旋转盘按住时在旋转盘上方弹出放大镜，红点带白边放大显示，不再被手指遮住。
- **美式八球完整规则**：开球、开放球台、选组、连击/换人、自由球、母球落袋、空杆、先碰错球、碰球后无球撞库/落袋、开球无效、8 号提前落袋、8 号与己方最后一球同杆、犯规时打进 8 号、开球 8 号重摆；自由练习模式不计胜负、不换人。
- **三档 AI**：几何候选 → 真实物理推演验证 → 走位/安全球评分；轻松档不推演且带明显误差，标准档推演候选，高手档多杆法/力度重试并按下一杆机会择优；详见 [`docs/ai.md`](docs/ai.md)。
- **操作**：单指滑动屏幕相对旋转球杆方向（实时假想球、目标球线、母球分离线、反弹预览，非法目标变红）；右侧边缘竖向力度滑杆（上下滑动 4% ~ 100%）；底部仅保留浮动旋转盘（拖红点）、±微调与击球按钮，无整块底板，把视觉区域留给球桌；自由球拖动全息母球后确认放置。
- **界面**：首页生涯战绩与模式/难度选择、规则弹窗、设置（跟随系统/English/简体中文、音效、瞄准辅助线）；对局 HUD 显示回合、双方球组与剩余球、球在滚动/对手思考状态、事件提示条；底部操作区去除大面板背景，仅保留带投影的浮动文字与控件；顶部含 `1P/3P` 视角切换、重置视角与菜单（对局记录、规则、设置、重新开球、返回大厅）；胜负结算页。
- **本地持久化**：自动存档 `saved_game_v1`（AIM/自由球/AI 思考等稳定阶段实时落盘；杀进程可恢复整局与日志/球组/自由球状态）；出杆前保存稳定局面，球滚动中杀进程重开回到击球前。主动离桌清档。
- **生涯战绩**：对局、胜率、进球、犯规、当前/最高连胜、八球获胜；仅统计人机对战中**人类玩家自己**的出杆、进球与犯规，对手（AI）的进球和犯规不计入，自由练习不计入。
- **音效（44.1kHz）**：球碰球与撞库均改用 CC0 真实录音——球碰球为 Freesound “billiard ball clack” by Za-Games（#539854），撞库为 “pool-ball-bounce-off-rail.wav” by mccarthy@bedmas.com（#42364），均为 CC0 1.0；皮头击球、胜负、UI 点击仍由 `tools/gen_sounds.py` 合成；落袋已按要求静音，`res/raw` 不再包含 `sfx_pocket.wav`。
- **中英双语**：默认跟随系统；应用内切换立即重建生效；文案全部走资源，带占位符一致性测试。

## 操作说明

| 场景 | 操作 |
|---|---|
| 瞄准 | 单指在屏幕上滑动，按水平位移相对旋转球杆（整屏宽约 150°）；`− / +` 每次微调 0.03° |
| 力度 | 上下滑动右侧边缘的竖向力度滑杆（向上增大，4% ~ 100%） |
| 旋转 | 在母球旋转盘上点击/拖动红点（高/低杆、左/右塞）；按住时上方放大镜实时放大显示红点位置 |
| 击球 | 点击「击球」 |
| 自由球 | 单指拖动台面上的半透明母球到合法位置，点击「确认放置」 |
| 视角 | 顶部 `1P/3P` 按钮切换第一/第三人称；第一人称视线与球杆方向一致；第三人称双指拖动旋转、捏合缩放；右上角按钮复位视角；非瞄准阶段双击台面复位 |
| 菜单 | 右上角菜单：对局记录 / 玩法说明 / 设置 / 重新开球 / 返回大厅 |

## 构建与测试

环境（本机路径按实际设置，不要写死入库）：

```bash
export JAVA_HOME=~/tools/jdk17
export ANDROID_HOME=~/Android/Sdk
export GRADLE=~/tools/gradle-8.9/bin/gradle
export BUILD_TOOLS=$ANDROID_HOME/build-tools/35.0.0
```

```bash
# 55 个 JVM 单元测试（物理、规则、AI、自对弈、战绩、中英文资源）
$GRADLE -p . testDebugUnitTest --console=plain

# Debug APK
JAVA_HOME=$JAVA_HOME ANDROID_HOME=$ANDROID_HOME $GRADLE -p . assembleDebug --console=plain

# Release APK（未签名）
$GRADLE -p . assembleRelease --console=plain
```

产物：`app/build/outputs/apk/debug/app-debug.apk`、`app/build/outputs/apk/release/app-release-unsigned.apk`。

Release 侧载签名（使用本机 debug keystore，仅用于分享安装，非上架签名）：

```bash
cd app/build/outputs/apk/release
$BUILD_TOOLS/zipalign -f -p 4 app-release-unsigned.apk app-release-aligned.apk
$BUILD_TOOLS/apksigner sign --ks ~/.android/debug.keystore --ks-key-alias androiddebugkey \
  --ks-pass pass:android --key-pass pass:android --out PoolBall-1.0.apk app-release-aligned.apk
$BUILD_TOOLS/apksigner verify --verbose PoolBall-1.0.apk | head -3
```

## 文档

- [`docs/architecture.md`](docs/architecture.md)：代码地图、状态流、存档结构、GL 分层
- [`docs/physics.md`](docs/physics.md)：物理模型、参数与验证要点
- [`docs/ai.md`](docs/ai.md)：三档 AI 候选/推演/安全球策略与结果
- [`docs/testing.md`](docs/testing.md)：单元测试清单、模拟器/真机验收、调试广播
- [`i18n.md`](i18n.md)：中英文资源与新增语言步骤
- [`AGENTS.md`](AGENTS.md)：给后续开发者的约束与完成定义

## 许可

Apache License 2.0，见 [LICENSE](LICENSE)。
