package com.hfq.poolball.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hfq.poolball.R
import com.hfq.poolball.data.AppSettings
import com.hfq.poolball.game.Difficulty

/** 首页/大厅：品牌区、生涯战绩、模式与难度选择、开始按钮、规则与设置。 */
@Composable
fun HomeScreen(
    ui: HomeUi,
    onStart: (Boolean, Difficulty) -> Unit,
    onUpdateSettings: (AppSettings) -> Unit,
    onPlayClick: () -> Unit,
) {
    val settings = ui.settings
    val career = ui.career
    var showSettings by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PoolColors.BgTop, PoolColors.BgMid, PoolColors.BgDeep))),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val g1 = Offset(size.width * 0.86f, size.height * 0.10f)
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0x3847B987), Color.Transparent), center = g1, radius = size.width * 0.92f),
                radius = size.width * 0.92f,
                center = g1,
            )
            val g2 = Offset(size.width * 0.05f, size.height * 0.62f)
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0x24EBCB83), Color.Transparent), center = g2, radius = size.width * 0.8f),
                radius = size.width * 0.8f,
                center = g2,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // 顶部固定栏：右上角玩法说明/设置
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    onClick = { onPlayClick(); showRules = true },
                    contentDescription = stringResource(R.string.home_rules),
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = PoolColors.Gold,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    onClick = { onPlayClick(); showSettings = true },
                    contentDescription = stringResource(R.string.cd_settings),
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        tint = PoolColors.Gold,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // 中间可滚动内容
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                Spacer(Modifier.height(8.dp))

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_title),
                            color = PoolColors.TextPrimary,
                            fontSize = 34.sp,
                            lineHeight = 38.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = TitleSerif,
                            letterSpacing = 1.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.home_subtitle),
                            color = PoolColors.TextSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    Box(Modifier.width(92.dp).height(70.dp)) {
                        PoolBallIcon(
                            8, 54.dp,
                            Modifier.align(Alignment.TopEnd).offset(x = (-4).dp, y = 0.dp),
                        )
                        PoolBallIcon(
                            9, 34.dp,
                            Modifier.align(Alignment.BottomStart).offset(x = 2.dp, y = (-3).dp),
                        )
                        PoolBallIcon(
                            1, 24.dp,
                            Modifier.align(Alignment.BottomEnd).offset(x = (-5).dp, y = (-2).dp),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 生涯战绩
                val cardShape = RoundedCornerShape(20.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(Color(0x9910261C))
                        .border(1.dp, PoolColors.Gold.copy(alpha = 0.20f), cardShape)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(PoolColors.Gold))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.home_career_title),
                            color = PoolColors.Gold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "8-BALL",
                            color = PoolColors.TextTertiary,
                            fontSize = 10.sp,
                            letterSpacing = 1.4.sp,
                            fontFamily = DisplayFont,
                        )
                    }
                    Spacer(Modifier.height(7.dp))
                    Row(Modifier.fillMaxWidth()) {
                        StatItem(career.gamesPlayed.toString(), stringResource(R.string.home_stat_games))
                        StatItem("${career.winRatePercent}%", stringResource(R.string.home_stat_win_rate))
                        StatItem(career.ballsPotted.toString(), stringResource(R.string.home_stat_potted))
                        StatItem(career.bestWinStreak.toString(), stringResource(R.string.home_stat_streak))
                    }
                }

                Spacer(Modifier.height(12.dp))
                SectionLabel(stringResource(R.string.home_mode_title))
                Spacer(Modifier.height(5.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModeCard(
                        title = stringResource(R.string.home_mode_match),
                        desc = stringResource(R.string.home_mode_match_desc),
                        selected = !settings.practiceMode,
                        onClick = { onUpdateSettings(settings.copy(practiceMode = false)) },
                        modifier = Modifier.weight(1f),
                    )
                    ModeCard(
                        title = stringResource(R.string.home_mode_practice),
                        desc = stringResource(R.string.home_mode_practice_desc),
                        selected = settings.practiceMode,
                        onClick = { onUpdateSettings(settings.copy(practiceMode = true)) },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (!settings.practiceMode) {
                    Spacer(Modifier.height(10.dp))
                    SectionLabel(stringResource(R.string.home_difficulty_title))
                    Spacer(Modifier.height(5.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Difficulty.entries.forEach { d ->
                            DifficultyPill(
                                text = difficultyName(d),
                                selected = settings.difficulty == d,
                                accent = difficultyAccent(d),
                                onClick = { onUpdateSettings(settings.copy(difficulty = d)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = difficultyDesc(settings.difficulty),
                        color = PoolColors.TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    SectionLabel(stringResource(R.string.home_breaker_title))
                    Spacer(Modifier.height(5.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DifficultyPill(
                            text = stringResource(R.string.home_breaker_you),
                            selected = settings.humanBreaks,
                            accent = PoolColors.Gold,
                            onClick = { onUpdateSettings(settings.copy(humanBreaks = true)) },
                            modifier = Modifier.weight(1f),
                        )
                        DifficultyPill(
                            text = stringResource(R.string.home_breaker_ai),
                            selected = !settings.humanBreaks,
                            accent = PoolColors.AccentBlue,
                            onClick = { onUpdateSettings(settings.copy(humanBreaks = false)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.home_footer),
                    modifier = Modifier.fillMaxWidth(),
                    color = PoolColors.TextTertiary,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    letterSpacing = 0.4.sp,
                )
                Spacer(Modifier.height(6.dp))
            }

            // 底部固定开始按钮
            GradientButton(
                text = stringResource(if (settings.practiceMode) R.string.home_start_practice else R.string.home_start_match),
                onClick = {
                    onPlayClick()
                    onStart(settings.practiceMode, settings.difficulty)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(top = 8.dp, bottom = 10.dp),
                height = 54.dp,
                fontSize = 17.5.sp,
                corner = 18.dp,
            )
        }
    }

    if (showSettings) {
        SettingsDialog(
            settings = settings,
            onUpdate = onUpdateSettings,
            onDismiss = { showSettings = false },
        )
    }
    if (showRules) {
        RulesDialog(onDismiss = { showRules = false })
    }
}

@Composable
private fun RowScope.StatItem(value: String, label: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = PoolColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = DisplayFont,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = PoolColors.TextSecondary,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ModeCard(
    title: String,
    desc: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .height(84.dp)
            .clip(shape)
            .background(if (selected) Color(0xFF173D2D) else Color(0x9910241B))
            .border(if (selected) 1.5.dp else 1.dp, if (selected) PoolColors.Gold else Color.White.copy(alpha = 0.08f), shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                color = if (selected) PoolColors.GoldBright else PoolColors.TextPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(if (selected) PoolColors.Gold else Color.Transparent)
                    .border(1.dp, if (selected) Color.Transparent else Color.White.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = PoolColors.Ink, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = desc,
            color = PoolColors.TextSecondary,
            fontSize = 10.5.sp,
            lineHeight = 13.5.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DifficultyPill(
    text: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(if (selected) PoolColors.Gold else Color(0x9910241B))
            .border(1.dp, if (selected) Color.Transparent else Color.White.copy(alpha = 0.08f), shape)
            .clickable(role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (selected) PoolColors.Ink else accent))
            Spacer(Modifier.width(6.dp))
            Text(
                text = text,
                color = if (selected) PoolColors.Ink else PoolColors.TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun difficultyName(d: Difficulty): String = when (d) {
    Difficulty.EASY -> stringResource(R.string.difficulty_easy)
    Difficulty.NORMAL -> stringResource(R.string.difficulty_normal)
    Difficulty.HARD -> stringResource(R.string.difficulty_hard)
}

@Composable
private fun difficultyDesc(d: Difficulty): String = when (d) {
    Difficulty.EASY -> stringResource(R.string.difficulty_easy_desc)
    Difficulty.NORMAL -> stringResource(R.string.difficulty_normal_desc)
    Difficulty.HARD -> stringResource(R.string.difficulty_hard_desc)
}

private fun difficultyAccent(d: Difficulty): Color = when (d) {
    Difficulty.EASY -> Color(0xFF62D49B)
    Difficulty.NORMAL -> Color(0xFF6FC3FF)
    Difficulty.HARD -> Color(0xFFF0A35E)
}
