# 架构与代码地图

## 分层

```text
app/src/main/java/com/hfq/poolball/
├── physics/PoolPhysics.kt      # 纯 Kotlin 物理：尺寸/常量、16 球刚体、摩擦/旋转/碰撞/落袋、瞄准辅助线
├── game/PoolMatch.kt           # 八球规则状态机：球权、分组、犯规、自由球、8 号胜负、日志、存档 JSON
├── ai/PoolAi.kt                # 三档 AI：几何候选 + 物理推演 + 走位/安全球 + 自由球摆放
├── data/
│   ├── CareerStats.kt          # 生涯战绩与 AppSettings 数据类
│   ├── TableTheme.kt           # 4 套球桌/球杆主题枚举与设置预览色
│   ├── PoolStore.kt            # SharedPreferences：设置/生涯/自动存档
│   └── SoundFx.kt              # SoundPool 封装（程序化 WAV）
├── i18n/AppLocale.kt           # attachBaseContext 包装语言
├── ui/
│   ├── Theme.kt                # 配色、字体、Material3 主题
│   └── (res) drawable/ic_launcher_background|foreground、mipmap-anydpi(-v26)/ic_launcher：8 号球自适应图标
│   ├── PoolUi.kt               # 不可变 UI 状态 GameUi/HomeUi/PoolUi → GL 快照
│   ├── CommonUi.kt             # 对话框外壳、设置/规则/确认弹窗、球图标、notice 文案格式化
│   ├── HomeScreen.kt           # 首页（模式/难度/生涯/设置/规则）
│   ├── GameControls.kt         # HUD、玩家球组卡、提示条、无底板浮动操作区、竖向力度条、旋转盘、结算
│   ├── GameScreen.kt           # 3D GL 挂载、菜单/记录/离开确认/重开确认、加载占位
│   └── gl/
│       ├── GlMath.kt           # 列主序矩阵、四元数→旋转矩阵
│       ├── PoolCamera.kt       # 相机姿态/矩阵、屏幕→台面射线、CameraController、触摸手势
│       ├── PoolMeshes.kt       # 球体、倒角盒、圆环、圆台、木框圆角顶轨、库边、袋口等网格
│       ├── PoolTextures.kt     # 程序化贴图（台呢/木纹/地板/地毯/皮革/枫木/球面/阴影，支持主题）
│       ├── TableThemes.kt      # 4 套主题配色规格（材质/灯光/球杆）
│       ├── PoolScene.kt        # 4 套主题独立房间布景（墙板/吧台/酒瓶/座椅/霓虹/球杆架等程序化几何）
│       ├── PoolSnapshot.kt     # GL 帧快照数据类（含 themeId/isReplay）
│       ├── PoolGLView.kt       # GLSurfaceView + MSAA 4x 配置
│       └── PoolRenderer.kt     # 着色器、灯光、阴影、球/球杆/辅助线/暗角渲染
├── PoolViewModel.kt            # 对局循环、输入、AI 调度、音效、战绩、自动存档、调试钩子
└── MainActivity.kt             # 单 Activity、edge-to-edge、前后台、debug 广播接收器
```

## 状态与数据流

```text
触摸/按钮 ──► PoolViewModel ──► PoolMatch.strike/confirmPlacement ...
                    │                    │
                    │                    ▼
                    │             PoolWorld.step(1/480) × N
                    │                    │ 物理事件（首碰/落袋/撞库/音效）
                    │                    ▼
                    │             PoolMatch.applyShotRules()
                    │                    │
                    ▼                    ▼
              PoolUi(GameUi, HomeUi) ──► Compose HUD/面板/弹窗
                    │
                    └─ GameUi.toGlSnapshot() ──► PoolGLView.updateSnapshot() ──► GL 线程 onDrawFrame
```

- `PoolViewModel` 是唯一可变状态持有者；UI 只读 `State<PoolUi>` 并回调 VM 方法。
- 对局循环：`viewModelScope` 常驻协程每 ~8ms 检查，前景且 `Phase.MOVING` 时把真实经过时间喂给 `PoolMatch.advance(dt)`（内部固定 480Hz 累加器）；每 ~16ms 发布一次 UI/GL 快照，保证球运动流畅。
- **精彩回放（只读录像 + 复杂度选最佳）**：`Phase.MOVING` 期间 VM 约每 24ms 记录一帧 `ReplayFrame(t, ballsSnapshot)`，开球前/一杆结算时补首尾帧，形成 `ReplayRecording(frames, duration, pottedCount, stars, tags, trackBallId, trackSwitchT)`。每杆写入 `lastReplay`；`analyzeShotComplexity` 对每颗进球计算切角（母球→球与球→袋口夹角，≥48° 记「薄球」）、目标球到袋口/母球到目标球距离（记「远台」）、袋前是否贴近库边且轨迹折返>0.35rad（记「翻袋」）、进球是否非第一碰球（记「组合球」）、多球进球（记「多球连进」）、制胜 8 号（记「制胜 8 号」）与母球走位距离，结合基础分给 1~5 星；开球杆（`shotCount<=1`）只按进球数与母球行程计分不贴薄球/翻袋等标签；犯规 -200 分且犯规/输球杆没有最佳资格。合法且进球>0 的杆按综合分取最高保存为 `bestReplay`。菜单/结算触发 `playLastReplay/playBestReplay` 后 `replayPlayback` 启动时间轴（默认 0.5×，可循环 0.5×/0.25×/1×），ticker 只推进回放时钟并发布 `PoolUi.replay = ReplayUi`；`sampleReplay` 在相邻录像帧间线性插值位置/速度并对四元数做 nlerp，落袋/下落帧不插值。回放期间不调用 `PoolMatch.advance`、不推进 AI 思考（若在 AI_THINKING 中进入会先取消 aiJob，退出时重新 `scheduleAiTurn`），不改写对局与存档；`ReplayUi.toGlSnapshot()` 生成 `isReplay=true, isMoving=true, interaction=ORBIT_ONLY` 的只读快照并携带 `ReplayCameraSnap`，`PoolRenderer` 跳过球杆出杆动画与球杆绘制。
- **回放默认追踪相机**：`chooseTrackedBall` 选第一颗落袋目标球（无进球退化为第一颗被母球击中的球，再退化为母球）并找其首次移动时刻作为切换点；`buildReplayUi` 在 `t<switchT` 跟随母球、之后跟随目标球，计算跨帧位移得到球前进方向；追踪位置用指数平滑（τ=0.15s），绕目标方位角（球前进方向 + π，相机在球后看向前方）用指数平滑（τ=0.75s）+ 最大角速度 0.85 rad/s（约 49°/s），拉远距离平滑 τ=0.60s；切换球/碰撞反弹时更柔和、不跳镜。`ReplayCameraSnap` 经快照传给 GL，`PoolCamera.buildReplay` 以固定俯仰 41°、基础距离 3.7m（乘 `camera.replayZoom`）构建矩阵。多球落袋（`pottedIds.size>=2`）时，切换后目标点改为所有落袋球当前坐标的质心，期望距离按 `3.7·(1.45+0.25·(n-2)) + max(0, 散布半径-0.25)·1.6` 拉远（上限 8.6m），距离用 τ=0.45s 指数平滑，从开球阶段起即采用拉远构图以容纳多颗进球。自动模式下 `CameraController.interactingReplay` 双指只调 `replayZoom`（0.55~1.8×）；回放单指拖动超过 touchSlop 后 `enterReplayManualIfNeeded` 用最新自动相机参数（PoolGLView 每帧 `setReplayAutoCamera`）初始化独立的 `renderReplayPose/renderReplayTarget`，无跳变切到手动自由视角并停止自动追踪，顶部显示「手动视角 · 点击恢复自动追踪」；手动下双指同时旋转+缩放，`resumeReplayAuto` 恢复追踪；点击「重播」只重置回放时间轴（`restartReplay` 置 `camInit=false` 重新初始化内部自动相机）而保留 `camera.replayManual` 与手动自由视角，不恢复自动追踪（实测重播后仍显示手动视角提示）；再次进入回放（`onReplayEnter`）才重置 `replayManual` 与 `replayZoom`。
- AI 在 `Dispatchers.Default` 对 `match.deepCopy(silent=true)` 做规划与推演，主线程只做最终核对（`serial`/`shotCount`/阶段）并应用方案；切后台取消 AI 任务，回前台按存档重新规划。
- 音效：物理层在 `collectSounds=true` 时写入 `PhysicsSound` 列表，VM 每帧 drain 并按强度排序最多播放 5 个；AI 推演副本 `collectSounds=false`。播放音量：球碰球 `0.98·i^1.5`（物理强度 `i=clamp(-vn/5, 0.02..1)`，慢速轻碰很轻、快速撞击才响；播放速率 `0.94+0.14·i`），撞库 `0.36+0.64·i`（撞库录音偏中低频，抬高音量以匹配球碰球响度），击球 `0.42+0.52·i`，落袋静音。

## 规则状态机（`PoolMatch`）

- 阶段：`PLACE_CUE`（人类自由球）→ `AIM` → `MOVING` → 结算为 `PLACE_CUE`/`AIM`/`AI_THINKING`/`GAME_OVER`。
- 玩家：`Players.HUMAN=0`、`Players.AI=1`；开球方由 `PoolMatch.breaker` 决定（首页「你先开球/对手先开球」选择，默认人类；自由练习固定人类）。对手先开球时初始 `currentPlayer=AI / phase=AI_THINKING / ballInHand=true / kitchenOnly=true`，由 AI 在开球线后放置母球并开球。
- 物理事件：`firstHit`（母球第一颗碰到的球）、`pottedOrder`、`railAfterContact`、`railBalls`（不同目标球撞库集合）。
- `applyShotRules(...)` 是可单测的规则核心（`internal`），负责：
  - 人类/AI 开球有效性（至少 4 颗目标球撞库或有非 8 球落袋；开球 8 号落袋重摆）；开球后不分组；
  - 开放球台：第一颗合法落袋的非 8 球决定组别；同时落两组时按落袋顺序第一颗；
  - 已分组：先碰己方组（清组后先碰 8 号）；合法进己方球连击，否则换人；
  - 犯规优先级：空杆 > 先碰错球 > 母球落袋 > 碰球后无球撞库/落袋（开球：母球落袋 > 开球无效）；犯规后对手全台自由球；
  - 8 号：清组后合法打进胜；犯规时打进、提前打进、与己方最后一球同杆打进均判负；
  - 自由练习：不判负、不换人、母球落袋重新放置、清台提示。
- **落袋物理**：球心进入袋口捕获圆后不立即判落袋，而是进入 `falling` 状态：保留水平入袋速度、受重力下落，并用随深度收窄的袋壁约束（`advanceFalling`）；当球完全低于台面（`y <= -BALL_R`）才标记 `pocketed`、记入 `pottedOrder` 并停止台面运动。`allStopped()` 会把 `falling` 视为运动中，因此一杆判定会等球真正落入袋内。GL 侧按入袋瞬间位置/速度积分袋内下落与袋壁碰撞，球沉到袋底/网兜以下后不再绘制（完全消失在袋内）。
- **库边切面与袋口碰撞（与可见几何严格一致）**：`PoolSpec` 定义 `CORNER_MOUTH_R=0.076`、`SIDE_MOUTH_R=0.056`、`CUSHION_JAW_CORNER=0.048`、`CUSHION_JAW_SIDE=0.012`；`PoolMeshes.cushions()` 的直库边与斜切端（鼻线 q=0 到后沿 cw）和物理 `CushionFaces` 的 XZ 线段/法线逐一对应。碰撞按“点—线段”最近点：投影在面内时严格按切面法线（直库或斜切面）推回并施加 `cushionImpulse`，超出端点时按圆润端点胶囊半径判定（共享鼻端只在斜切面保留圆角避免重复冲量）。落袋捕获圆心向洞内偏移（角袋 0.022m/半径 0.076，中袋 0.0m/半径 0.046，`Pocket.captureX/captureZ`），并在捕获、袋内下落、AI 瞄准、放球校验与 GL 袋内动画中统一使用；因此球会先碰斜切面再在洞口内下落。角袋片元遮罩轮廓按 `CORNER_MOUTH_R/0.066×1.08` 同步缩放。
- **库边斜面向内收**：`PoolMeshes.cushions()` 截面中，台内侧斜面过球心高度点 (q=0, y=BALL_R) 并向台内上方倾斜 14°（底部外移约 7.1mm、顶部内收约 0.5mm，与台面形成锐角），鼻端 r=7.5mm 圆弧与顶面直线/前斜面双切，后沿 r=4.5mm 圆弧及袋口端部 r=4.8mm 圆角倒角保留；物理碰撞仍以球心高度 q=0 的鼻线为基准，与视觉一致。
- 每次结算把结构化 `Notice` 追加到 `log`（最多 120 条）并更新 `resultSeq`；文案在 UI 按当前语言格式化，不在引擎写死文本。

## 生涯统计

- 仅 `MATCH` 模式累计；`PoolViewModel.onShotResolved` 把 `PoolMatch.lastShotShooter` 传给 `CareerStats.withShot(...)`，只有 `Players.HUMAN` 的出杆才累加 `totalShots / ballsPotted / fouls`，AI 的进球、犯规与出杆直接忽略；自由练习不记任何生涯数据。
- 对局结束按 `winner` 累计 `gamesPlayed/gamesWon/currentWinStreak/bestWinStreak/eightBallWins`；同一局用 `careerRecordedFor == matchSerial` 防止重复结算。

## 自动存档

- 键：`poolball_prefs/saved_game_v1`（JSON，`version=1`）。字段：mode、difficulty、seed、currentPlayer、humanGroup/aiGroup、breakDone、phase、ballInHand、kitchenOnly、placeX/Z、winner/winReason、shotCount、lastShotFoul、lastShotShooter（新字段，缺省回退人类）、16 颗球的位置/四元数/落袋标记/袋号、log。
- 落盘时机：
  1. 新开/重开一局（PLACE_CUE）；
  2. 确认放置母球进入 AIM；
  3. 人类击球**之前**（因此球滚动中杀进程重开回到击球前）；
  4. 每杆结算后的稳定阶段（AIM / PLACE_CUE / AI_THINKING）；若轮到 AI，恢复后由 VM 重新调用 `PoolAi.plan`（种子由 `seed/shotCount/分组/是否自由球` 决定，可复现同一杆）；
  5. 结算 GAME_OVER 或主动离桌时清除。
- 读档容错：缺字段/非法枚举/坏球数据回退默认值；`phase=MOVING` 归一为可继续稳定状态；母球不在台面且非自由球时自动转 PLACE_CUE；位置非法时重置建议点。测试见 `PoolMatchTest.jsonFromMovingOrMalformedStateRecoversSafely`。

## 3D 渲染管线（`PoolRenderer`）

1. 地面与地毯：地板 → 地毯（不透明、深度写入）。
2. 地面阴影层（关深度测试、开混合、关深度写）：极宽环境遮蔽 → 圆角矩形 SDF 球台轮廓大阴影（`texShadowTable`，映射到 3.90m×2.60m 平面，台外形成柔和半影）→ 桌腿脚垫接触阴影（4 个径向柔影）。此时只有地面/地毯，随后台身绘制会覆盖阴影内部，只保留台外投影。
3. 台身：桌腿/柱头/柱脚 → 底板 → 裙板 → 台呢（全部胡桃木材质带法线贴图；台呢带绒布法线 + sheen + 纤维贴图）。
4. 台呢阴影层（关深度测试、开混合、关深度写）：每颗球三层阴影（接触核心 → 柔和环境晕 → 按单一中心大平面顶灯方向轻微偏移的柔影）→ 球杆单一连续软影（中心灯 (0,1.36,0)，按杆身高度向远离灯心偏移，半影随高度按 0.46m 等效灯面半径放大；横向 9 车道 alpha 渐变 + 纵向 26 段连续插值，外层柔晕 + 内层柔影，裁剪在台呢可玩区域内）。该层先画在台呢上，随后库边/木框/球/球杆覆盖其上，避免与台呢深度精度冲突。
5. 木框与库边：圆角木框顶轨（法线贴图）→ 巧粉 → 库边（同台呢绒布贴图 + 同密度法线 + 同强度 sheen；截面鼻端 r=7.5mm / 后沿 r=4.5mm 圆角，袋口斜切端再做 4.8mm 圆角过渡）→ 袋兜内壁/袋底（rail 侧木纹倒角与木纹纵壁、袋口内壁与袋底深色菱形网篮纹理；台呢/木框/底板在片元着色器中按袋口遮罩 discard 真实开孔）→ 顶轨瞄点（不透明）。
6. 球、球杆：球（落袋后在袋兜内受重力下落、与袋壁/袋底碰撞反弹并停稳，GL 侧渲染同步；物理在球完全沉到洞口以下才判定落袋）→ 球杆（瞄准/出杆动画，关闭深度测试 + `glCullFace(GL_FRONT)` 背面剔除，抬高的杆尾自然越过库边/木框不被切开，且避免圆柱背面覆盖受光正面）。
7. 半透明辅助层（深度测试开、写关）：假想球环/目标线/分离线/撞库预览、自由球光环与半透明预览球。
8. 全屏暗角（`gl_VertexID` 全屏三角形）；帧末判断出杆/落袋动画是否仍需 `requestRender()`。

注意：unlit 阴影 shader 的 `aUv` 必须绑定到顶点布局的 **location 2**（网格布局为 0=pos、1=normal、2=uv）；若误绑到 1，会把法线 (0,1,0) 当 UV 采样到阴影贴图边角导致所有纹理阴影不可见。

除球体外，场景材质统一走通用 `lit` shader：三点暖光（低垂、带衰减）、半球环境光、冷色补光、Blinn-Phong 主高光 + 清漆锐高光 + 宽柔高光晕、程序化环境反射、金属染色、雾化与高光肩部压缩；并支持：
- **切线空间法线映射**：`uNormalTex`（纹理单元 2）+ `uBump` + `uNormalScale`；fragment 中用 `dFdx/dFdy(vWorldPos)` 与法线贴图 UV 的导数构造 TBN，采样法线贴图并扰动几何法线。黑胡桃木法线（512²，与木纹贴图共用低弯曲高度场：克制的细丝理 + 轻微导管浅槽，连续高度避免断崖）、枫木球杆法线（128×256 顺纹）、台呢/库边微织纹法线（256² 可平铺、台呢按 16×8 平铺、库边网格 UV 按世界米换算约 0.79 贴图/米并乘 8 倍法线缩放，与台呢纹素密度一致）均走此通道。法线贴图保持 alpha=255（避免 Android Bitmap 预乘 alpha 污染 RGB）。
- **绒布 sheen**：`uSheen/uSheenPower/uSheenColor`，`pow(1-N·V, power) * sheen * (0.55+0.45*diff)`，台呢与库边统一 `.44/3.0/(.17,.33,.24)`，形成掠射角绒面泛光。
- **库边圆角截面与袋口斜切**：`PoolMeshes.cushions()` 改为圆角截面挤出——鼻端圆角半径 7.5mm、后沿圆角 4.5mm，端面用完整截面的扇形封口，所有可见棱边均平滑过渡（不再使用独立圆柱包布，避免位置错位）；靠袋口端面做斜切（角袋 `cornerJawBevel=0.034m`、中袋 `sideJawBevel=0.012m`，外沿朝袋口方向收，切口从桌边开口朝桌内）；库边 UV 与台呢同密度（`K=1/1.27`），避免旧版 v 方向被压缩成条纹。
- 圆角顶轨网格由剖面沿长边挤出并封口，法线由相邻边平均。

**球体专用 `ballProg`（线性空间 PBR 风格）**：
- 球面贴图按 sRGB→线性（`pow(tex, 2.2)`）后参与光照，输出走 ACES 影调映射 + gamma，获得高对比、饱和但不过曝的漆面球。
- 场景改为**单一大型平面顶灯**（中心 `(0,1.36,0)`，约 1.32m×0.48m）：通用 lit shader 用 3×3 面积采样平均得到宽阔柔和光池；球体 shader 用中心方向 + 宽热核/中光斑/大光晕近似大面光源倒影，反射光比漫射光更接近白色。
- 环境反射来自 `PoolTextures.envBitmap(theme)` 生成的 1024×512 等距柱状环境贴图（`uEnvTex`，纹理单元 1）：上半球为暗色天花 + 单个大的暖色矩形灯罩 + 天花梁剪影 + 两侧壁灯，下半球为台呢倒影；`atan(R.z, -R.x)` 对齐反射方位，配合 Schlick Fresnel 产生边缘高光/台呢反射。配色由主题决定。
- **主题系统（球桌与球杆）**：`data/TableTheme.kt` 定义 4 套主题 id（`classic/midnight/neon/cherry`）及设置预览色，`AppSettings.theme` 持久化到 `poolball_prefs.table_theme`（旧设置缺省经典黑胡桃）；`TableThemes.kt` 为每套主题提供 `TableThemeSpec`（台呢/纤维/织线、木纹/地板/枫木三档色、地毯 8 色、环境渐变/灯罩/壁灯/台呢反光色、顶灯与球面光色、清屏色、台呢绒光、地板/地毯 tint、球杆 5 段与巧粉配色）。
- **主题房间布景（`PoolScene.kt`）**：`PoolScene.build(themeId)` 用 `SceneBuilder` 把倒角盒/圆柱/圆环灯管合并成按 `SceneMat`（贴图类型`WOOD/MAPLE/NONE`、颜色、高光、环境反射、金属/清漆、自发光、雾化）+ 墙面归属分组的多批网格。房间外壳 `HALF_X=3.28 / HALF_Z=2.92 / FLOOR_Y=-0.80 / WALL_TOP=2.30`：四面墙、木护墙板与分格条、踢脚线/腰线/顶角线；四套主题各自布置背墙家具（边柜/酒柜、瓶阵、油画/圆环霓虹/巨型霓虹 8）、扶手椅、吧台与吧凳、圆桌、木桶、壁灯、落地霓虹与球杆架。`PoolRenderer.uploadScene` 上传各组 VAO/VBO，`applyThemeIfNeeded` 切主题时重建并释放旧场景网格；`drawRoom(cam)` 在房间外壳后绘制，`wallSide=0..3` 的部件按相机是否位于该墙内侧决定可见性（相机转到墙外侧时连同墙面/挂画/霓虹/背吧台一起隐藏，形成剖面房间，不遮挡球台）。所有部件为不透明几何，复用现有单顶灯 lit shader：除 `uEmissive` 自发光外，lit 片元着色器新增 `uPLCount/uPLPos[4]/uPLColor[4]/uPLRange[4]`，在 `bindLitFrame` 由 `PoolScene.lights(themeId)` 写入最多 4 盏局部真实点光源（暖色壁灯/落地灯、蓝/青色霓虹与吧台灯），按距离平滑截断 + `1/(0.34+1.15d²)` 衰减计算漫反射与高光，墙壁、家具、球台都会受到对应光池/霓虹染色。细节道具均由 `SceneBuilder` 的 `box/cyl/cylX/cylZ/sphere/torusYZ/torusXZ` 组合：褶皱灯罩壁灯、带灯泡的落地灯、酒瓶酒标/瓶颈封套、高脚杯、醒酒器、果盘、精装书、啤酒塔、调酒壶、木桶铜箍/龙头、立式音箱与霓虹圈、抱枕/软包纽扣/滚边的扶手椅、盆栽等。`PoolSnapshot.themeId` 随快照传入 GL；`PoolRenderer.applyThemeIfNeeded` 检测到变化时在 GL 线程删除旧彩色贴图，重新生成并上传木纹/台呢/库边绒布/地板/地毯/环境/枫木贴图（法线贴图共用），同时逐帧更新灯光色、球面光色、清屏色、绒光/sheen、地板/地毯/巧粉与球杆 5 段着色。主题只影响渲染，不触碰物理、规则与存档对局数据。
- 底接触 AO（球心高度推 `bottomAO`）与邻球接触 AO（光栅化前按 2R+5.2cm 内邻球方向/数量算 `uNeighborDir/uNeighborAO/uNeighborShade`）同时削弱漫射与环境光，邻球接触面与球堆缝隙更暗、更立体。
- 母球使用偏冷白平衡 tint 抵消暖光，保持象牙白；幽灵母球复用同一 shader，半透明混合。
- 球体网格 64×44 细分；仍使用四元数旋转矩阵 `T * R(q) * S(R)`，刷新率与物理姿态同步。

## 球杆姿态与杆影

- 真实比例：杆身总长 1.42m，握把 0.34m + 前肢 1.04m + 象牙白先角 0.028m + 蓝色巧粉皮头 0.012m（旧版先角 58mm/皮头 52mm 过长，已缩回真实比例）；皮头末端收圆（r .0061→.0048）。
- 材质：枫木前肢使用淡奶油色低对比细直纹 `mapleBitmap()`、`mapleNormalBitmap()` 低 bump（0.30）与半哑光清漆（spec .52/coat .42/env .46）；握把深色亚麻纹、金属接牙环、象牙白先角与蓝色巧粉皮头。
- 杆影 `appendCueShadow`：按单个大平面顶灯中心 `(0,1.36,0)` 把杆身各点投影到台呢平面（`shadow = p + (p - L) * h/(Ly - h)`）；由于灯面很大，半影半宽 `rad*(1+k)+0.46k` 随高度迅速变宽，杆尾更宽更虚；单条影子用横向 9 车道 alpha 渐变 + 纵向 26 段连续插值（外层宽柔晕 + 内层较实影），无三重影、无硬边方块，并裁剪在台呢可玩区域内。

## 球杆命中/出杆辅助

- 瞄准/出杆的杆尖与母球间隙 `gap = 0.008 + 0.030·power`（米），出杆动画在 70ms 内从该位置加速到 0.004m 触球，再收杆抬起 0.09m。
- 自适应仰角 `cueElevation`：从杆尖水平位置沿反向射线求离开木框内沿 `|x|=VIS_L / |z|=VIS_W` 的时刻 `t`，结合杆尖高度与木框/袋口圈顶面高度（杆半径 11.5mm + 4.5mm 间隙；袋口附近额外加高），求最小仰角；下限 5.5°、上限 58°，避免杆尾切进木框或袋口铜圈。
- 球杆阴影按仰角缩短水平投影，并用 Liang–Barsky 裁剪到台呢可玩矩形，不会飘到台外或地毯上。

## 相机与交互

- 默认第三人称 `yaw=180°`（母球端看向摆球端）、`pitch=37°`、`distance=5.05m`、`FOV_Y=38°`、目标点 `(-0.23, 0, 0)`（把球台略微上移，露出更多球杆与近端袋口）。
- **回放相机**：`PoolRenderer` 在自动模式下对 `snap.replayCamera!=null` 使用 `PoolCamera.buildReplay` 自动追踪镜头，`camera.replayManual=true` 时改用独立手动轨道 `PoolCamera.build(camera.renderReplayPose, aspect, camera.renderReplayTarget)`；`PoolCamera.buildFrame` 在 `snap.isReplay=true` 时跳过 1P 分支回到第三人称轨道；`PoolGLView.updateSnapshot` 同步 `camera.interactingReplay` 并在进入回放时重置 `replayZoom`，退出回放后自动恢复原 1P/轨道相机状态；回放快照 `isMoving=true` 冻结实时轨道中心，不追逐回放中滚动的球。
- **第一人称相机**（`PoolCamera.buildFirstPerson`）：机位在母球/放置预览后方 `renderFpBack`（默认 `FP_BACK=1.28m`，双指捏合可调 `0.72m~2.35m`）、离台面 `FP_EYE_H=0.46m`；朝向为母球前方 `FP_AHEAD=1.15m`、`FP_TARGET_Y=0.02m`（约下俯 10°），`FP_FOV_Y=64°`；抬高机位让球杆不再像贴近镜头般粗大，同时保留母球/瞄准辅助线在画面中心的清晰构图。第一人称下双指只改变机位距离，不旋转 yaw/pitch，保证视角始终与球杆方向一致；重置视角会同时把 1P 缩放复位到 1.28m。视线水平投影与 `aimDir` 严格重合，因此瞄准/滑动时镜头与球杆方向始终一致。击球后（MOVING/AI 回合无 `aiming`/`ghostCue`）冻结在最近一次击球站位 `shotCue/shotDir` 观看球路，不跟随母球飞行；落袋/清台后回到第三人称。`CameraController.firstPersonState` 驱动顶部 `1P/3P` 按钮高亮与 GL `renderFirstPerson`，重置视角会退出第一人称。
- 屏幕→台面：用当前帧相机矩阵（第一人称用 `buildFrame` 同一矩阵）重建射线，与 `y=BALL_R` 水平面求交；PLACE 模式单指拖动自由球；第三人称下双指拖动旋转、捏合缩放，ORBIT_ONLY 模式单指拖动带惯性、双击复位；第一人称下禁用旋转/惯性，双指捏合只调整机位后移距离（`renderFpBack`，0.72m~2.35m），保持“视角=球杆方向”。
- **相对滑动瞄准**：AIM 模式单指按下不改变瞄准角，移动时以水平位移比例 `dx/width` 调 `PoolViewModel.rotateAimBySwipe`，整屏宽度旋转 `AIM_SWIPE_DEG=150°`（不再使用触点绝对定位）；底部 `< / >` 按钮单击微调 0.03°（`AIM_FINE_STEP_DEG=0.03`），`LaunchedEffect(pressed)` 在按住 280ms 后每 50ms 连续触发一次，支持连续变化。
- **第三人称旋转中心随母球微调（带冻结与缓动）**：`PoolCamera.orbitTargetFor(snap)` 以球台基准点 `(-0.23, 0, 0)` 为底，按 `ORBIT_CUE_FOLLOW=0.70` 向母球位置靠拢（保留 30% 球台基准偏移）；`eyeOf / build / screenToPlane` 都使用 `CameraController.renderOrbitTarget`。`PoolGLView.updateSnapshot` 每次把快照交给 `CameraController.onSnapshot`：首次快照直接对齐；`snap.isMoving=true`（`Phase.MOVING`，球在滚动）时取消未完成的目标动画并把中心冻结在当前值，镜头绝不跟随滚动的母球；球停稳后若目标位置变化，用 560ms `DecelerateInterpolator(1.8)` 从当前位置平滑移动到新中心，期间由 `onChanged → requestRender` 自驱动渲染。自由球放置阶段保持基准中心，避免拖动全息母球时相机跟随造成指针映射反馈漂移；母球不在台面时回退到最近击球位置。按需求保留 30% 球台基准偏移，旋转/缩放时兼顾球台整体构图与母球位置；在最小缩放 1.5m 的极端角落置球时母球会靠近画面边缘，可双指放大或切换 1P。
- 旋转方向：双指/单指向右拖动（dx>0）时 yaw 增大，相机向左绕台、画面跟随手指向右转；向左拖动则反向（`PoolOrbitTouchListener` 与 `PoolCamera.rotateByDrag` 使用同一符号约定）。
- 旋转盘放大镜：`SpinPad` 按下时通过 `onDraggingChange` 上报 `GameScreen`，以根布局 `BottomStart` 独立浮层在旋转盘上方弹出 `SpinLoupe`（放大母球 + 带白边红点 + 杆法文字）；放大镜不参与 `ControlPanel` 测量，弹出/隐藏不会改变底部控件布局高度；松手时 `finally` 复位隐藏。
- **右侧竖向力度滑杆** `VerticalPowerControl`：贴在屏幕右缘，向上滑动增大力度（1.0）、向下减小（0.04）；用 `awaitEachGesture { awaitFirstDown + drag }` 实现连续拖动，不依赖 Compose Slider 默认样式；仅在人类 AIM 阶段显示。
- **底部浮动操作区**：去除整块操作面板背景，仅保留带文字阴影的目标/提示与浮动控件（左下 64dp 旋转盘、中间 `< / >` 微调按钮、右下胶囊形击球按钮；微调按钮按住约 280ms 后每 50ms 连续触发）；自由球/滚动/对手思考状态同样改为无底板浮动文字行，视觉区域尽量让给球桌。

## 首页与设置

- 首页：面向 360dp 宽真机做单屏紧凑布局。结构为「顶部固定栏（右上角玩法说明信息图标 + 设置齿轮图标）+ 中间 `weight(1f)` 可滚动内容（3D 球图标标题、生涯战绩 4 项指标、模式卡人机对战/自由练习、难度三档带说明、开球方选择你先开球/对手先开球，存入 `AppSettings.humanBreaks` / `poolball_prefs.human_breaks`，人机对战生效，自由练习固定玩家开球、页脚）+ 底部固定开始按钮」。移除原「离线 · 真实物理」徽标与底部重复的玩法说明/设置文字按钮；极小屏时仅中间内容滚动，开始按钮保持固定。`PoolMatch` 记录 `breaker` 并随存档/深拷贝保存；对手先开球时初始阶段为 `AI_THINKING`、`ballInHand=true,kitchenOnly=true`，由 AI 规划厨房线后放球并开球。
- 设置弹窗：语言（跟随系统/English/简体中文）、音效开关、瞄准辅助线开关；修改语言后 `Activity.recreate()` 即时生效（VM 保留整局）。
- 首页模式/难度修改立即写入偏好，进程重启后恢复。

## 音效资源

`res/raw/` 共 6 个 16-bit 单声道 **44100Hz** WAV：`sfx_ball_hit / sfx_cue_strike / sfx_cushion / sfx_win / sfx_lose / sfx_ui_click`。其中 `sfx_ball_hit.wav` 与 `sfx_cushion.wav` 使用 CC0 真实录音，其余 4 个由 `tools/gen_sounds.py`（numpy）合成，重新生成：`python3 tools/gen_sounds.py`（脚本不会覆盖两个真实录音文件）。落袋音效已移除：`SoundFx` 不再加载 `sfx_pocket`，`PoolViewModel.drainPhysicsSounds()` 对 `SoundKind.POCKET` 直接忽略。

## 袋口真实开孔

- `PoolTextures.pocketCutMaskBitmap()` 按 `PoolMeshes.pocketShapesWorld()` 的 6 个袋口轮廓生成 1024×584 遮罩，映射世界矩形 `POCKET_CUT_MIN_X/MAX_X/MIN_Z/MAX_Z`；lit 片元着色器在 `uUseCut>0.5` 时采样 `uCutMask`（纹理单元 3），对木框顶轨、台呢与底板 `discard`，真实切出半圆形袋口缺口，洞口周围木框保留原木纹。
- `PoolMeshes.pocketCavityMeshes()` 生成 `woodBevel / woodWalls / darkWalls / floor`：木框位置顶面与纵壁之间是木纹圆弧倒角（4 段四分之一圆弧），开后孔内侧壁为木纹纵壁；台呢侧内壁与袋底为深色菱形网篮纹理（亮度提升 + 轻微 emissive，不再一片黑）。

- `sfx_ball_hit`（CC0 真实录音）：Freesound **“billiard ball clack” by Za-Games**，sound #539854，许可证 CC0 1.0（https://freesound.org/people/Za-Games/sounds/539854/）。原录音 44.1kHz 单声道，解码为 WAV 后去除直流、按峰值归一化到 0.90 并做首尾极短淡化；保留真实碰撞的密集模态、约 0.24s 自然余韵与环境感（质心约 2.1kHz，能量主要在 800~2500Hz 并带 2.5k~6k 清脆泛音）。
- `sfx_cue_strike`：皮头冲击瞬态 900~5500Hz + 360~3700Hz 模态；质心约 0.87kHz，800~2500Hz 约 66%，衰减约 42ms，较球碰球柔和的“啪/笃”。
- `sfx_cushion`（CC0 真实录音）：Freesound **“pool-ball-bounce-off-rail.wav” by mccarthy@bedmas.com**，sound #42364，许可证 CC0 1.0（https://freesound.org/people/mccarthy@bedmas.com/sounds/42364/）。截取 366~606ms 的单次撞库冲击（约 0.24s），去直流、按峰值归一化到 0.88 并做 2ms 淡入/25ms 淡出；质心约 0.36kHz，200~800Hz 占约 93%，呈真实橡胶库边 + 木轨的闷实撞击声。
