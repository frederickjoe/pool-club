package com.hfq.poolball.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hfq.poolball.PoolViewModel
import com.hfq.poolball.R
import com.hfq.poolball.game.Notice
import com.hfq.poolball.game.NoticeType
import com.hfq.poolball.game.Phase
import com.hfq.poolball.game.Players
import com.hfq.poolball.ui.gl.CameraController
import com.hfq.poolball.ui.gl.PoolSnapshot
import com.hfq.poolball.ui.gl.PoolGLView
import kotlinx.coroutines.delay

/**
 * 对局屏：全屏 3D GL 球台 + Compose HUD 覆盖层。
 * 顶部：返回/菜单/回合指示/双方球组与剩余球；底部：瞄准/力度/旋转/击球 或 自由球放置面板；
 * 菜单可打开对局记录、玩法、设置、重新开球；结束弹出胜负结算。
 */
@Composable
fun GameScreen(ui: PoolUi, vm: PoolViewModel) {
    val game = ui.game ?: return
    val camera = remember { CameraController() }
    val firstPerson by camera.firstPersonState
    val replayManual by camera.replayManualState

    var showMenu by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var showRerackConfirm by remember { mutableStateOf(false) }
    var spinDragging by remember { mutableStateOf(false) }

    val banner = game.banner
    LaunchedEffect(banner?.id) {
        if (banner != null) {
            delay(3400)
            vm.dismissBanner(banner.id)
        }
    }
    // 新开一局/重新开球时把相机缓动回默认视角
    LaunchedEffect(game.matchId) {
        camera.cancelReset()
        camera.resetAnimated()
    }

    val replay = ui.replay
    val snapshot = if (replay != null) replay.toGlSnapshot(game.shotSeq) else game.toGlSnapshot()
    Box(Modifier.fillMaxSize().background(PoolColors.BgDeep)) {
        Pool3DView(
            snapshot = snapshot,
            camera = camera,
            onAimDrag = { dxFraction ->
                if (replay == null && game.phase == Phase.AIM && game.currentPlayer == Players.HUMAN) {
                    vm.rotateAimBySwipe(dxFraction)
                }
            },
            onTablePoint = { x, z ->
                if (replay == null && game.phase == Phase.PLACE_CUE && game.currentPlayer == Players.HUMAN) {
                    vm.placeAtTable(x, z)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (replay != null) {
            ReplayOverlay(
                replay = replay,
                manual = replayManual,
                onResumeTracking = { camera.resumeReplayAuto() },
                onClose = vm::stopReplay,
                onRestart = { camera.resetReplayView(); vm.restartReplay() },
                onCycleSpeed = vm::cycleReplaySpeed,
            )
        } else {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 6.dp, start = 10.dp, end = 10.dp),
        ) {
            TopBar(
                game = game,
                firstPerson = firstPerson,
                onHome = {
                    if (game.phase == Phase.GAME_OVER) vm.leaveToHome() else showLeaveConfirm = true
                },
                onToggleView = {
                    vm.playClick()
                    camera.toggleFirstPerson()
                },
                onResetCamera = { camera.resetAnimated() },
                onMenu = { showMenu = true },
            )
            Spacer(Modifier.height(8.dp))
            PlayerStrip(game)
            BannerBar(game)
        }

        if (game.phase == Phase.GAME_OVER) {
            GameOverOverlay(
                game = game,
                onPlayAgain = { vm.playClick(); vm.restartCurrent() },
                onHome = { vm.leaveToHome() },
                canReplayBest = game.hasBestReplay,
                onReplayBest = { vm.playBestReplay() },
            )
        } else {
            // 右侧竖向力度滑杆：只在人类瞄准阶段出现，贴着右边缘，不占用底部视觉区域
            if (game.phase == Phase.AIM && game.currentPlayer == Players.HUMAN) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 2.dp, bottom = 116.dp),
                ) {
                    VerticalPowerControl(
                        value = game.power,
                        onValueChange = vm::setPower,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                ControlPanel(
                    game = game,
                    onAimLeft = { vm.nudgeAimFine(-1) },
                    onAimRight = { vm.nudgeAimFine(1) },
                    onSpin = { s, t -> vm.setSpin(s, t) },
                    onShoot = { vm.shoot() },
                    onConfirmPlacement = { vm.confirmPlacement() },
                    onSpinDragging = { spinDragging = it },
                )
            }
            // 旋转盘放大镜独立于底部操作区布局：弹出时不会把底部控件顶上去
            if (spinDragging && game.phase == Phase.AIM && game.currentPlayer == Players.HUMAN) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .padding(start = 4.dp, bottom = 122.dp),
                ) {
                    SpinLoupe(side = game.sideTip, top = game.topTip)
                }
            }
        }

        if (showMenu) {
            GameMenuDialog(
                onDismiss = { showMenu = false },
                onReplayLast = { showMenu = false; vm.playLastReplay() },
                onReplayBest = { showMenu = false; vm.playBestReplay() },
                hasLastReplay = game.hasLastReplay,
                hasBestReplay = game.hasBestReplay,
                onLog = { showMenu = false; showLog = true },
                onRules = { showMenu = false; showRules = true },
                onSettings = { showMenu = false; showSettings = true },
                onRerack = { showMenu = false; showRerackConfirm = true },
                onLeave = { showMenu = false; showLeaveConfirm = true },
            )
        }
        if (showLog) {
            LogDialog(game = game, onDismiss = { showLog = false })
        }
        if (showRules) {
            RulesDialog(onDismiss = { showRules = false })
        }
        if (showSettings) {
            SettingsDialog(
                settings = ui.home.settings,
                onUpdate = vm::updateSettings,
                onDismiss = { showSettings = false },
            )
        }
        if (showLeaveConfirm) {
            ConfirmDialog(
                title = stringResource(R.string.leave_title),
                body = stringResource(R.string.leave_body),
                confirmText = stringResource(R.string.leave_confirm),
                cancelText = stringResource(R.string.leave_cancel),
                danger = true,
                onConfirm = {
                    showLeaveConfirm = false
                    vm.leaveToHome()
                },
                onDismiss = { showLeaveConfirm = false },
            )
        }
        if (showRerackConfirm) {
            ConfirmDialog(
                title = stringResource(R.string.menu_rerack_confirm_title),
                body = stringResource(R.string.menu_rerack_confirm_body),
                confirmText = stringResource(R.string.menu_rerack),
                cancelText = stringResource(R.string.leave_cancel),
                onConfirm = {
                    showRerackConfirm = false
                    vm.restartCurrent()
                },
                onDismiss = { showRerackConfirm = false },
            )
        }
        }
    }
}

@Composable
private fun Pool3DView(
    snapshot: PoolSnapshot,
    camera: CameraController,
    onAimDrag: (Float) -> Unit,
    onTablePoint: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val glView = remember(context, camera) { PoolGLView(context, camera) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestTablePoint by rememberUpdatedState(onTablePoint)
    val latestAimDrag by rememberUpdatedState(onAimDrag)
    var glReady by remember(glView) { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, glView) {
        glView.onTablePoint = { x, z -> latestTablePoint(x, z) }
        glView.onAimDrag = { dx -> latestAimDrag(dx) }
        glView.onFirstFrame = { glReady = true }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onTablePoint = null
            glView.onAimDrag = null
            glView.onFirstFrame = null
            glView.onPause()
        }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(
            factory = { glView },
            update = { view ->
                view.onTablePoint = { x, z -> latestTablePoint(x, z) }
                view.onAimDrag = { dx -> latestAimDrag(dx) }
                view.updateSnapshot(snapshot)
            },
            modifier = Modifier.fillMaxSize(),
        )
        // 首帧前（尤其模拟器/切语言重建 Activity 时）显示占位，避免黑屏突兀
        if (!glReady) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(PoolColors.BgMid, PoolColors.BgDeep))),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PoolBallIcon(8, 68.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.loading_table),
                        color = PoolColors.TextSecondary,
                        fontSize = 13.sp,
                        letterSpacing = 0.6.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun GameMenuDialog(
    onDismiss: () -> Unit,
    onReplayLast: () -> Unit,
    onReplayBest: () -> Unit,
    hasLastReplay: Boolean,
    hasBestReplay: Boolean,
    onLog: () -> Unit,
    onRules: () -> Unit,
    onSettings: () -> Unit,
    onRerack: () -> Unit,
    onLeave: () -> Unit,
) {
    PoolDialogSurface(title = stringResource(R.string.menu_title), onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            MenuRow(stringResource(R.string.menu_resume), onDismiss, highlight = true)
            MenuRow(stringResource(R.string.menu_replay_last), onReplayLast, enabled = hasLastReplay)
            MenuRow(stringResource(R.string.menu_replay_best), onReplayBest, enabled = hasBestReplay)
            MenuRow(stringResource(R.string.menu_log), onLog)
            MenuRow(stringResource(R.string.menu_rules), onRules)
            MenuRow(stringResource(R.string.menu_settings), onSettings)
            MenuRow(stringResource(R.string.menu_rerack), onRerack)
            MenuRow(stringResource(R.string.menu_leave), onLeave, danger = true)
        }
    }
}

@Composable
private fun MenuRow(
    text: String,
    onClick: () -> Unit,
    highlight: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(14.dp)
    val color = when {
        !enabled -> PoolColors.TextTertiary.copy(alpha = 0.55f)
        danger -> PoolColors.Danger
        highlight -> PoolColors.Gold
        else -> PoolColors.TextPrimary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .background(if (highlight) Color(0x331B4A37) else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 15.sp,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "›",
            color = color.copy(alpha = if (enabled) 0.6f else 0.25f),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun LogDialog(game: GameUi, onDismiss: () -> Unit) {
    PoolDialogSurface(
        title = stringResource(R.string.log_title),
        onDismiss = onDismiss,
        modifier = Modifier.fillMaxHeight(0.78f),
        fillHeight = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp)
                .padding(bottom = 14.dp),
        ) {
            val log = game.log
            if (log.isEmpty()) {
                Text(
                    text = stringResource(R.string.log_empty),
                    color = PoolColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 18.dp),
                )
            } else {
                val listState = rememberLazyListState()
                LaunchedEffect(log.size) {
                    listState.scrollToItem((log.size - 1).coerceAtLeast(0))
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    itemsIndexed(log) { index, notice ->
                        val text = noticeText(notice)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "%02d".format(index + 1),
                                color = PoolColors.TextTertiary,
                                fontSize = 10.5.sp,
                                fontFamily = DisplayFont,
                                modifier = Modifier.width(28.dp).padding(top = 2.dp),
                            )
                            Text(
                                text = text,
                                color = noticeColor(notice),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun noticeColor(n: Notice): Color = when (n.type) {
    NoticeType.FOUL_SCRATCH, NoticeType.FOUL_ILLEGAL_BREAK, NoticeType.FOUL_NO_BALL_HIT,
    NoticeType.FOUL_WRONG_FIRST, NoticeType.FOUL_NO_RAIL,
    NoticeType.LOSE_EARLY_EIGHT, NoticeType.LOSE_EIGHT_WITH_LAST, NoticeType.LOSE_EIGHT_ON_FOUL,
    NoticeType.PRACTICE_CUE_SCRATCH -> Color(0xFFF0A49B)
    NoticeType.WIN_EIGHT, NoticeType.GROUP_ASSIGNED -> PoolColors.Gold
    NoticeType.CONTINUE_TURN, NoticeType.POT -> PoolColors.TextPrimary
    else -> PoolColors.TextSecondary
}
