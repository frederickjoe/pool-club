package com.hfq.poolball.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hfq.poolball.R
import com.hfq.poolball.game.BallGroup
import com.hfq.poolball.game.Difficulty
import com.hfq.poolball.game.Phase
import com.hfq.poolball.game.Players
import com.hfq.poolball.game.WinReason
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------------------------------------------------------- 顶部 HUD

@Composable
fun TopBar(
    game: GameUi,
    firstPerson: Boolean,
    onHome: () -> Unit,
    onToggleView: () -> Unit,
    onResetCamera: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(onClick = onHome, contentDescription = stringResource(R.string.cd_back)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = PoolColors.Gold, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            TurnPill(game)
        }
        Spacer(Modifier.width(8.dp))
        ViewModeButton(firstPerson = firstPerson, onToggle = onToggleView)
        Spacer(Modifier.width(6.dp))
        GlassIconButton(onClick = onResetCamera, contentDescription = stringResource(R.string.cd_reset_camera)) {
            Icon(Icons.Default.Refresh, contentDescription = null, tint = PoolColors.Gold, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(6.dp))
        GlassIconButton(onClick = onMenu, contentDescription = stringResource(R.string.cd_menu)) {
            Icon(Icons.Default.Menu, contentDescription = null, tint = PoolColors.Gold, modifier = Modifier.size(20.dp))
        }
    }
}

/** 第一人称 / 第三人称视角切换按钮：显示当前模式（1P / 3P），点击切换。 */
@Composable
private fun ViewModeButton(firstPerson: Boolean, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val desc = stringResource(if (firstPerson) R.string.cd_third_person else R.string.cd_first_person)
    val label = stringResource(if (firstPerson) R.string.view_mode_fp_short else R.string.view_mode_tp_short)
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(42.dp)
            .clip(shape)
            .background(if (firstPerson) Color(0xCC1B4A37) else Color(0xB30B1F17))
            .border(1.dp, if (firstPerson) PoolColors.Gold.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.10f), shape)
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (firstPerson) PoolColors.GoldBright else PoolColors.Gold,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
private fun TurnPill(game: GameUi) {
    val text: String
    val color: Color
    when {
        game.phase == Phase.GAME_OVER -> {
            text = stringResource(R.string.hud_turn_over); color = PoolColors.Danger
        }
        game.phase == Phase.MOVING -> {
            text = stringResource(R.string.hud_turn_moving); color = PoolColors.AccentGreen
        }
        game.phase == Phase.AI_THINKING -> {
            text = stringResource(R.string.hud_turn_thinking); color = PoolColors.AccentBlue
        }
        game.currentPlayer == Players.HUMAN -> {
            text = stringResource(R.string.hud_turn_you); color = PoolColors.Gold
        }
        else -> {
            text = stringResource(R.string.hud_turn_ai); color = PoolColors.AccentBlue
        }
    }
    val pulsing = game.phase == Phase.MOVING || game.phase == Phase.AI_THINKING
    val transition = rememberInfiniteTransition(label = "turn_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(720, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "turn_pulse_alpha",
    )
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .background(Color(0xBF0A1E16))
            .border(1.dp, color.copy(alpha = 0.40f), shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color.copy(alpha = if (pulsing) pulse else 1f)))
        Spacer(Modifier.width(7.dp))
        Text(
            text = text,
            color = color,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.0.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun PlayerStrip(game: GameUi) {
    if (game.practice) {
        PracticeCard(game)
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val humanActive = game.currentPlayer == Players.HUMAN && (game.phase == Phase.AIM || game.phase == Phase.PLACE_CUE)
        val aiThinking = game.currentPlayer == Players.AI && game.phase == Phase.AI_THINKING
        val eightActive = game.balls.firstOrNull { it.id == 8 }?.pocketed == false
        PlayerCard(
            modifier = Modifier.weight(1f),
            name = stringResource(R.string.hud_player_you),
            group = game.humanGroup,
            openTable = game.openTable,
            remaining = game.remainingHuman,
            active = humanActive,
            accent = PoolColors.Gold,
            thinking = false,
            showEightTarget = game.humanGroup != null && game.remainingHuman.isEmpty() && eightActive,
        )
        PlayerCard(
            modifier = Modifier.weight(1f),
            name = stringResource(R.string.hud_player_ai),
            group = game.aiGroup,
            openTable = game.openTable,
            remaining = game.remainingAi,
            active = aiThinking,
            accent = PoolColors.AccentBlue,
            thinking = aiThinking,
            showEightTarget = game.aiGroup != null && game.remainingAi.isEmpty() && eightActive,
        )
    }
}

@Composable
private fun groupLabel(group: BallGroup?): String = when (group) {
    BallGroup.SOLIDS -> stringResource(R.string.hud_group_solids)
    BallGroup.STRIPES -> stringResource(R.string.hud_group_stripes)
    null -> stringResource(R.string.hud_group_open)
}

@Composable
private fun PlayerCard(
    modifier: Modifier,
    name: String,
    group: BallGroup?,
    openTable: Boolean,
    remaining: List<Int>,
    active: Boolean,
    accent: Color,
    thinking: Boolean,
    showEightTarget: Boolean,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (active) Color(0xD90D2A1F) else Color(0xB30A2018))
            .border(1.dp, if (active) accent.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.08f), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = PoolColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            Text(
                text = groupLabel(if (openTable) null else group),
                color = if (openTable) PoolColors.TextSecondary else accent,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (thinking) {
                PulsingDots(accent)
            } else if (active) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            when {
                showEightTarget -> {
                    PoolBallIcon(8, 18.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.hud_group_eight), color = PoolColors.TextSecondary, fontSize = 10.5.sp, maxLines = 1)
                }
                openTable -> {
                    Text(stringResource(R.string.ctrl_target_any), color = PoolColors.TextTertiary, fontSize = 10.5.sp, maxLines = 1)
                }
                remaining.isEmpty() -> {
                    Text(stringResource(R.string.hud_cleared), color = PoolColors.TextTertiary, fontSize = 10.5.sp, maxLines = 1)
                }
                else -> {
                    remaining.forEach { id -> PoolBallIcon(id, 18.dp) }
                }
            }
        }
    }
}

@Composable
private fun PracticeCard(game: GameUi) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xB30A2018))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.hud_practice), color = PoolColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.hud_practice_potted, game.pottedCount), color = PoolColors.AccentGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("8-BALL", color = PoolColors.TextTertiary, fontSize = 9.5.sp, letterSpacing = 1.2.sp, fontFamily = DisplayFont)
        }
        Spacer(Modifier.height(7.dp))
        val frac = (game.pottedCount / 15f).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(Color(0xFF173528))) {
            if (frac > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(PoolColors.AccentGreen, PoolColors.Gold))),
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Row(Modifier.height(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val active = game.balls.filter { it.id in 1..15 && !it.pocketed }
            active.take(9).forEach { PoolBallIcon(it.id, 16.dp) }
            if (active.size > 9) {
                Spacer(Modifier.width(4.dp))
                Text("+${active.size - 9}", color = PoolColors.TextSecondary, fontSize = 10.5.sp)
            }
            if (active.isEmpty()) {
                Text(stringResource(R.string.hud_cleared), color = PoolColors.TextTertiary, fontSize = 10.5.sp)
            }
        }
    }
}

@Composable
fun BannerBar(game: GameUi) {
    val banner = game.banner ?: return
    val texts = banner.notices.take(3).map { noticeText(it) }.filter { it.isNotEmpty() }
    if (texts.isEmpty()) return
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(shape)
            .background(Color(0xE60A1E16))
            .border(1.dp, PoolColors.Gold.copy(alpha = 0.30f), shape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(PoolColors.Gold))
        Spacer(Modifier.width(8.dp))
        Text(
            text = texts.joinToString("  ·  "),
            color = PoolColors.TextPrimary,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PulsingDots(color: Color) {
    val transition = rememberInfiniteTransition(label = "dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(780, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "dots_phase",
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (i in 0 until 3) {
            val a = (phase + i * 0.26f) % 1f
            val tri = if (a < 0.5f) a * 2f else (1f - a) * 2f
            Box(Modifier.size(4.dp).clip(CircleShape).background(color.copy(alpha = 0.25f + 0.75f * tri)))
        }
    }
}

// ---------------------------------------------------------------- 浮动操作区（无背景面板）

/** 浮在台呢/球台之上的文字阴影，去掉大面板底色后仍保证可读性。 */
private val FloatingShadow = Shadow(Color.Black.copy(alpha = 0.90f), Offset(0f, 1.5f), 4f)
private val FloatingTextStyle = TextStyle(shadow = FloatingShadow)

@Composable
fun ControlPanel(
    game: GameUi,
    onAimLeft: () -> Unit,
    onAimRight: () -> Unit,
    onSpin: (Float, Float) -> Unit,
    onShoot: () -> Unit,
    onConfirmPlacement: () -> Unit,
    onSpinDragging: (Boolean) -> Unit,
) {
    val humanTurn = game.currentPlayer == Players.HUMAN
    Box(Modifier.fillMaxWidth()) {
        when {
            game.phase == Phase.PLACE_CUE && humanTurn -> PlaceCueControls(game, onConfirmPlacement)
            game.phase == Phase.AIM && humanTurn -> AimControls(
                game = game,
                onAimLeft = onAimLeft,
                onAimRight = onAimRight,
                onSpin = onSpin,
                onShoot = onShoot,
                onSpinDragging = onSpinDragging,
            )
            game.phase == Phase.AI_THINKING -> ThinkingStrip(game)
            game.phase == Phase.MOVING -> MovingStrip()
            else -> ThinkingStrip(game)
        }
    }
}

@Composable
private fun PlaceCueControls(game: GameUi, onConfirm: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 12.dp)) {
            Box(Modifier.padding(top = 4.dp).size(6.dp).clip(CircleShape).background(PoolColors.Gold))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(if (game.kitchenOnly) R.string.ctrl_place_hint_kitchen else R.string.ctrl_place_hint),
                color = PoolColors.TextPrimary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                style = FloatingTextStyle,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (!game.placeValid) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.ctrl_place_invalid),
                color = Color(0xFFFF8A80),
                fontSize = 11.sp,
                style = FloatingTextStyle,
            )
        }
        Spacer(Modifier.height(9.dp))
        GradientButton(
            text = stringResource(R.string.ctrl_confirm_place),
            onClick = onConfirm,
            modifier = Modifier.width(232.dp),
            enabled = game.placeValid,
            height = 46.dp,
            fontSize = 15.sp,
            corner = 23.dp,
        )
    }
}

@Composable
private fun AimControls(
    game: GameUi,
    onAimLeft: () -> Unit,
    onAimRight: () -> Unit,
    onSpin: (Float, Float) -> Unit,
    onShoot: () -> Unit,
    onSpinDragging: (Boolean) -> Unit,
) {
    val baseTarget = targetGroupText(game)
    val hitId = game.guide?.guide?.hitBallId ?: -1
    val hitLegal = game.guide?.hitLegal ?: true
    val targetText = if (hitId != -1 && hitLegal) {
        stringResource(R.string.ctrl_target_label, baseTarget + " · " + stringResource(R.string.ball_number, hitId))
    } else {
        stringResource(R.string.ctrl_target_label, baseTarget)
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // 顶部一行目标提示 + 一行操作提示（浮动文字，无底板）
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (hitLegal) PoolColors.Gold else PoolColors.Danger))
            Spacer(Modifier.width(6.dp))
            Text(
                text = targetText,
                color = if (hitLegal) PoolColors.GoldBright else Color(0xFFFF8A80),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = FloatingTextStyle,
            )
        }
        Spacer(Modifier.height(1.dp))
        Text(
            text = stringResource(if (hitLegal) R.string.ctrl_aim_hint else R.string.ctrl_aim_hint_illegal),
            color = if (hitLegal) PoolColors.TextSecondary else Color(0xFFFF8A80),
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = FloatingTextStyle,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 左下旋转盘
            Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SpinPad(
                    side = game.sideTip, top = game.topTip, size = 64.dp,
                    onSpin = onSpin, onDraggingChange = onSpinDragging,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = spinLabel(game.sideTip, game.topTip),
                    color = PoolColors.TextSecondary,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = FloatingTextStyle,
                )
            }
            Spacer(Modifier.weight(1f))
            // 中间：微调瞄准
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallRoundButton(
                        text = "<",
                        onClick = onAimLeft,
                        contentDescription = stringResource(R.string.cd_aim_left),
                        size = 40.dp,
                    )
                    SmallRoundButton(
                        text = ">",
                        onClick = onAimRight,
                        contentDescription = stringResource(R.string.cd_aim_right),
                        size = 40.dp,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.ctrl_aim_fine),
                    color = PoolColors.TextSecondary,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    style = FloatingTextStyle,
                )
            }
            Spacer(Modifier.weight(1f))
            // 右下击球
            GradientButton(
                text = stringResource(R.string.ctrl_shoot),
                onClick = onShoot,
                modifier = Modifier.width(92.dp),
                height = 64.dp,
                fontSize = 16.5.sp,
                corner = 32.dp,
            )
        }
    }
}

@Composable
private fun targetGroupText(game: GameUi): String = when {
    game.practice -> stringResource(R.string.ctrl_target_any)
    game.openTable -> stringResource(R.string.ctrl_target_any)
    game.humanGroup == BallGroup.SOLIDS -> if (game.remainingHuman.isEmpty()) stringResource(R.string.hud_group_eight) else stringResource(R.string.hud_group_solids)
    game.humanGroup == BallGroup.STRIPES -> if (game.remainingHuman.isEmpty()) stringResource(R.string.hud_group_eight) else stringResource(R.string.hud_group_stripes)
    else -> stringResource(R.string.ctrl_target_any)
}

@Composable
private fun spinLabel(side: Float, top: Float): String {
    val hasSide = abs(side) >= 0.08f
    val hasTop = abs(top) >= 0.08f
    return when {
        !hasSide && !hasTop -> stringResource(R.string.ctrl_spin_center)
        hasTop && !hasSide -> stringResource(if (top > 0) R.string.ctrl_spin_top else R.string.ctrl_spin_back)
        !hasTop -> stringResource(if (side > 0) R.string.ctrl_spin_right else R.string.ctrl_spin_left)
        top > 0 && side > 0 -> stringResource(R.string.ctrl_spin_top_right)
        top > 0 -> stringResource(R.string.ctrl_spin_top_left)
        side > 0 -> stringResource(R.string.ctrl_spin_back_right)
        else -> stringResource(R.string.ctrl_spin_back_left)
    }
}

@Composable
private fun MovingStrip() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PoolBallIcon(0, 30.dp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                stringResource(R.string.ctrl_moving),
                color = PoolColors.TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                style = FloatingTextStyle,
            )
            Text(
                stringResource(R.string.ctrl_moving_sub),
                color = PoolColors.TextSecondary,
                fontSize = 10.sp,
                style = FloatingTextStyle,
            )
        }
        Spacer(Modifier.width(10.dp))
        PulsingDots(PoolColors.Gold)
    }
}

@Composable
private fun ThinkingStrip(game: GameUi) {
    val sub = when (game.difficulty) {
        Difficulty.EASY -> stringResource(R.string.ctrl_ai_sub_easy)
        Difficulty.NORMAL -> stringResource(R.string.ctrl_ai_sub_normal)
        Difficulty.HARD -> stringResource(R.string.ctrl_ai_sub_hard)
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PoolBallIcon(8, 30.dp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                stringResource(R.string.ctrl_ai_thinking),
                color = PoolColors.TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                style = FloatingTextStyle,
            )
            Text(
                sub,
                color = PoolColors.TextSecondary,
                fontSize = 10.sp,
                style = FloatingTextStyle,
            )
        }
        Spacer(Modifier.width(10.dp))
        PulsingDots(PoolColors.AccentBlue)
    }
}

/** 圆形微调按钮：点击单步，按住约 0.28s 后每 50ms 连续触发一次。 */
@Composable
private fun SmallRoundButton(
    text: String,
    onClick: () -> Unit,
    contentDescription: String,
    size: Dp = 44.dp,
) {
    val latestOnClick by rememberUpdatedState(onClick)
    val pressed = remember { mutableStateOf(false) }
    LaunchedEffect(pressed.value) {
        if (!pressed.value) return@LaunchedEffect
        latestOnClick()
        delay(280)
        while (isActive) {
            delay(50)
            latestOnClick()
        }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(if (pressed.value) 0xE61B4A37 else 0xCC153226))
            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed.value = true
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed.value = false
                    }
                }
            }
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
                onClick { latestOnClick(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = PoolColors.Gold, fontSize = 21.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp)
    }
}

/** 右侧竖向力度滑杆：向上滑动增大力度（1.0），向下减小（0.04）。 */
@Composable
fun VerticalPowerControl(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnChange by rememberUpdatedState(onValueChange)
    val desc = stringResource(R.string.cd_power_slider)
    val fraction = ((value.coerceIn(0.04f, 1f) - 0.04f) / 0.96f).coerceIn(0f, 1f)
    Column(
        modifier = modifier.width(52.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.ctrl_power),
            color = PoolColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            style = FloatingTextStyle,
        )
        Text(
            text = "${(value * 100f).roundToInt()}%",
            color = PoolColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = DisplayFont,
            style = FloatingTextStyle,
        )
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .width(46.dp)
                .height(184.dp)
                .semantics { contentDescription = desc }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val thumbR = 8.dp.toPx()
                        fun map(y: Float): Float {
                            val usable = (size.height - 2f * thumbR).coerceAtLeast(1f)
                            val f = 1f - ((y - thumbR) / usable).coerceIn(0f, 1f)
                            return 0.04f + f * 0.96f
                        }
                        val down = awaitFirstDown(requireUnconsumed = false)
                        latestOnChange(map(down.position.y))
                        down.consume()
                        drag(down.id) { change ->
                            latestOnChange(map(change.position.y))
                            change.consume()
                        }
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val thumbR = 8.dp.toPx()
            val trackW = 8.dp.toPx()
            val top = thumbR
            val bottom = h - thumbR
            val usable = (bottom - top).coerceAtLeast(1f)
            val thumbY = top + (1f - fraction) * usable
            // 细长半透明暗色轨道，不占额外背景
            drawRoundRect(
                color = Color(0xB314241D),
                topLeft = Offset(cx - trackW / 2f, top),
                size = Size(trackW, usable),
                cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
            )
            // 已填充部分从底部绿 → 顶部金/红渐变
            clipRect(left = 0f, top = thumbY, right = w, bottom = h) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFFE07A72), Color(0xFFEBCB83), Color(0xFF5ED49B)),
                        startY = top,
                        endY = bottom,
                    ),
                    topLeft = Offset(cx - trackW / 2f, top),
                    size = Size(trackW, usable),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
                )
            }
            // 刻度点
            for (t in floatArrayOf(0.25f, 0.5f, 0.75f)) {
                drawCircle(Color.White.copy(alpha = 0.42f), 1.3.dp.toPx(), Offset(cx, top + (1f - t) * usable))
            }
            // 拖柄
            drawCircle(PoolColors.Gold.copy(alpha = 0.26f), thumbR + 4.dp.toPx(), Offset(cx, thumbY))
            drawCircle(Color(0xFF0B1F17), thumbR + 1.dp.toPx(), Offset(cx, thumbY))
            drawCircle(PoolColors.GoldBright, thumbR, Offset(cx, thumbY))
            drawCircle(Color.White.copy(alpha = 0.55f), thumbR * 0.35f, Offset(cx - thumbR * 0.3f, thumbY - thumbR * 0.32f))
        }
    }
}

/** 母球击球点旋转盘：拖动红点设置高低杆与左右塞；按住时回调 [onDraggingChange]。 */
@Composable
fun SpinPad(
    side: Float,
    top: Float,
    size: Dp,
    onSpin: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    onDraggingChange: (Boolean) -> Unit = {},
) {
    val latestOnSpin by rememberUpdatedState(onSpin)
    val latestOnDragging by rememberUpdatedState(onDraggingChange)
    val desc = stringResource(R.string.cd_spin_pad)
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = desc }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val cx = this.size.width / 2f
                    val cy = this.size.height / 2f
                    val ballR = minOf(cx, cy) - 3.dp.toPx()
                    val travel = ballR * 0.64f
                    fun emit(pos: Offset) {
                        val nx = ((pos.x - cx) / travel).coerceIn(-1f, 1f)
                        val ny = ((pos.y - cy) / travel).coerceIn(-1f, 1f)
                        latestOnSpin(nx * 0.52f, -ny * 0.52f)
                    }
                    val down = awaitFirstDown(requireUnconsumed = false)
                    latestOnDragging(true)
                    try {
                        emit(down.position)
                        down.consume()
                        drag(down.id) { change ->
                            emit(change.position)
                            change.consume()
                        }
                    } finally {
                        latestOnDragging(false)
                    }
                }
            },
    ) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val ballR = minOf(cx, cy) - 3.dp.toPx()
        drawSpinVisual(cx, cy, ballR, side, top)
    }
}

/** 旋转盘/放大镜共用的母球与红点绘制。 */
private fun DrawScope.drawSpinVisual(cx: Float, cy: Float, ballR: Float, side: Float, top: Float) {
    // 阴影
    drawCircle(Color.Black.copy(alpha = 0.32f), ballR + 1.dp.toPx(), Offset(cx, cy + 1.8.dp.toPx()))
    // 母球底色
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFF4EFE2), Color(0xFFC7BEA9)),
            center = Offset(cx - ballR * 0.30f, cy - ballR * 0.34f),
            radius = ballR * 1.5f,
        ),
        radius = ballR,
        center = Offset(cx, cy),
    )
    drawCircle(Color(0xFF2A3B31), ballR, Offset(cx, cy), style = Stroke(1.2.dp.toPx()))
    // 十字辅助线 + 最大偏移圈
    val guide = Color(0xFF20332A)
    drawLine(guide.copy(alpha = 0.22f), Offset(cx - ballR * 0.80f, cy), Offset(cx + ballR * 0.80f, cy), 1.dp.toPx())
    drawLine(guide.copy(alpha = 0.22f), Offset(cx, cy - ballR * 0.80f), Offset(cx, cy + ballR * 0.80f), 1.dp.toPx())
    drawCircle(guide.copy(alpha = 0.15f), ballR * 0.64f, Offset(cx, cy), style = Stroke(1.dp.toPx()))
    drawCircle(guide.copy(alpha = 0.32f), 1.6.dp.toPx(), Offset(cx, cy))
    // 杆尖红点（外圈带白边，放大镜下也清晰）
    val mx = cx + (side / 0.52f).coerceIn(-1f, 1f) * ballR * 0.64f
    val my = cy + (-top / 0.52f).coerceIn(-1f, 1f) * ballR * 0.64f
    drawCircle(Color.Black.copy(alpha = 0.25f), 6.4.dp.toPx(), Offset(mx, my + 1.dp.toPx()))
    drawCircle(Color.White.copy(alpha = 0.95f), 6.2.dp.toPx(), Offset(mx, my))
    drawCircle(Color(0xFFD9342B), 5.2.dp.toPx(), Offset(mx, my))
    drawCircle(Color(0xFFFF9A8E), 1.9.dp.toPx(), Offset(mx - 1.4.dp.toPx(), my - 1.7.dp.toPx()))
}

/**
 * 旋转盘放大镜浮层：手指按住旋转盘时显示在控制面板上方，
 * 用更大的母球和带白边的红点显示当前击球点，避免手指遮挡。
 */
@Composable
fun SpinLoupe(side: Float, top: Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .width(124.dp)
            .clip(shape)
            .background(Color(0xF20C241B))
            .border(1.dp, PoolColors.Gold.copy(alpha = 0.45f), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.ctrl_spin),
            color = PoolColors.Gold,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.height(5.dp))
        Canvas(Modifier.size(88.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val ballR = minOf(cx, cy) - 2.dp.toPx()
            drawSpinVisual(cx, cy, ballR, side, top)
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = spinLabel(side, top),
            color = PoolColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------- 结算 / 记录 / 菜单

@Composable
fun GameOverOverlay(
    game: GameUi,
    onPlayAgain: () -> Unit,
    onHome: () -> Unit,
    canReplayBest: Boolean = false,
    onReplayBest: () -> Unit = {},
) {
    val humanWon = game.winner == Players.HUMAN
    val shape = RoundedCornerShape(28.dp)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3020806))
            .clickable(interactionSource = interaction, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xFF112C21), Color(0xFF081811))))
                .border(1.dp, (if (humanWon) PoolColors.Gold else Color.White).copy(alpha = 0.35f), shape)
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(108.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf((if (humanWon) PoolColors.Gold else PoolColors.TextSecondary).copy(alpha = 0.28f), Color.Transparent),
                            ),
                        ),
                )
                PoolBallIcon(8, 80.dp)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(if (humanWon) R.string.over_win else R.string.over_lose),
                color = if (humanWon) PoolColors.GoldBright else PoolColors.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                fontFamily = TitleSerif,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = winReasonText(game.winReason, humanWon),
                color = PoolColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverStat(Modifier.weight(1f), stringResource(R.string.over_shots, game.shots))
                OverStat(Modifier.weight(1f), stringResource(R.string.over_potted, game.pottedCount))
            }
            Spacer(Modifier.height(18.dp))
            GradientButton(
                text = stringResource(R.string.over_play_again),
                onClick = onPlayAgain,
                modifier = Modifier.fillMaxWidth(),
                height = 54.dp,
                fontSize = 16.sp,
                corner = 18.dp,
            )
            if (canReplayBest) {
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = stringResource(R.string.over_replay_best),
                    onClick = onReplayBest,
                    modifier = Modifier.fillMaxWidth(),
                    height = 44.dp,
                )
            }
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = stringResource(R.string.over_home),
                onClick = onHome,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
            )
        }
    }
}

@Composable
private fun OverStat(modifier: Modifier, text: String) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x66183A2C))
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = PoolColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun winReasonText(reason: WinReason?, humanWon: Boolean): String {
    val loserIsHuman = !humanWon
    return when (reason) {
        WinReason.LEGAL_EIGHT -> stringResource(if (humanWon) R.string.over_reason_legal_you else R.string.over_reason_legal_ai)
        WinReason.EARLY_EIGHT -> stringResource(if (loserIsHuman) R.string.over_reason_early_you else R.string.over_reason_early_ai)
        WinReason.EIGHT_WITH_LAST_BALL -> stringResource(if (loserIsHuman) R.string.over_reason_last_you else R.string.over_reason_last_ai)
        WinReason.EIGHT_ON_FOUL -> stringResource(if (loserIsHuman) R.string.over_reason_foul_you else R.string.over_reason_foul_ai)
        null -> stringResource(if (humanWon) R.string.over_reason_legal_you else R.string.over_reason_legal_ai)
    }
}


// ---------------------------------------------------------------- 精彩回放覆盖层

/** 精彩回放覆盖层：顶部标题+退出，底部进度条/重播/慢动作倍率切换；中间留给球台自由旋转缩放。 */
@Composable
fun ReplayOverlay(
    replay: ReplayUi,
    manual: Boolean = false,
    onResumeTracking: () -> Unit = {},
    onClose: () -> Unit,
    onRestart: () -> Unit,
    onCycleSpeed: () -> Unit,
) {
    val title = stringResource(if (replay.kind == 1) R.string.replay_best else R.string.replay_last)
    val slow = stringResource(R.string.replay_slow)
    val speedText = when (replay.speed) {
        1f -> "1"
        0.25f -> "0.25"
        else -> "0.5"
    }
    val pillShape = RoundedCornerShape(50)
    val tagLabels = replay.tags.take(4).map { shotTagLabel(it) }
    val tagLine = tagLabels.joinToString(" · ")
    val starLine = if (replay.stars > 0) "★".repeat(replay.stars) + "☆".repeat(5 - replay.stars) else ""
    Box(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 6.dp, start = 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(42.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier
                        .clip(pillShape)
                        .background(Color(0xD90B1F17))
                        .border(1.dp, PoolColors.Gold.copy(alpha = 0.65f), pillShape)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(PoolColors.Gold))
                    Spacer(Modifier.width(8.dp))
                    Text(text = title, color = PoolColors.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                if (replay.pottedCount > 0 && (starLine.isNotEmpty() || tagLine.isNotEmpty())) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = listOf(starLine, tagLine).filter { it.isNotEmpty() }.joinToString("  ·  "),
                        color = PoolColors.GoldBright,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 1.5f), 4f)),
                    )
                }
                if (manual) {
                    Spacer(Modifier.height(7.dp))
                    val chipShape = RoundedCornerShape(50)
                    Text(
                        text = stringResource(R.string.replay_resume_auto),
                        color = PoolColors.GoldBright,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(chipShape)
                            .background(Color(0xD90B1F17))
                            .border(1.dp, PoolColors.Gold.copy(alpha = 0.40f), chipShape)
                            .clickable(role = Role.Button, onClick = onResumeTracking)
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    )
                }
            }
            GlassIconButton(onClick = onClose, contentDescription = stringResource(R.string.cd_replay_close)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = PoolColors.Gold,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.18f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(replay.progress.coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(PoolColors.Gold),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ReplayPillButton(text = stringResource(R.string.replay_restart), onClick = onRestart)
                ReplayPillButton(text = "$speedText× · $slow", onClick = onCycleSpeed, highlight = true)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(if (manual) R.string.replay_hint_manual else R.string.replay_hint),
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 10.5.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 1.5f), 4f)),
            )
        }
    }
}

@Composable
private fun ReplayPillButton(text: String, onClick: () -> Unit, highlight: Boolean = false) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .height(42.dp)
            .clip(shape)
            .background(if (highlight) PoolColors.Gold else Color(0xCC0B1F17))
            .border(1.dp, if (highlight) Color.Transparent else Color.White.copy(alpha = 0.16f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (highlight) PoolColors.Ink else PoolColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}


@Composable
private fun shotTagLabel(tag: ShotTag): String = stringResource(
    when (tag) {
        ShotTag.THIN_CUT -> R.string.tag_thin_cut
        ShotTag.BANK -> R.string.tag_bank
        ShotTag.COMBINATION -> R.string.tag_combination
        ShotTag.LONG -> R.string.tag_long
        ShotTag.MULTI_POT -> R.string.tag_multi_pot
        ShotTag.WINNING_EIGHT -> R.string.tag_winning_eight
    }
)
