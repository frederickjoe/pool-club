package com.hfq.poolball.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hfq.poolball.R
import com.hfq.poolball.data.AppLocaleTags
import com.hfq.poolball.data.AppSettings
import com.hfq.poolball.data.TableTheme
import com.hfq.poolball.game.Notice
import com.hfq.poolball.game.NoticeType
import com.hfq.poolball.game.Players

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return if (c is Activity) c else null
}

/** 2D 球图标：实色/花色 + 号码白圆 + 高光与暗边，首页、HUD 与结算通用。 */
@Composable
fun PoolBallIcon(number: Int, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            val c = this.center
            val base = ballColor(number)
            if (number == 0) {
                drawCircle(PoolColors.BallWhite, radius, c)
            } else if (isStripeBall(number)) {
                drawCircle(PoolColors.BallWhite, radius, c)
                val ballPath = Path().apply { addOval(Rect(c.x - radius, c.y - radius, c.x + radius, c.y + radius)) }
                clipPath(ballPath) {
                    drawRect(
                        color = base,
                        topLeft = Offset(c.x - radius, c.y - radius * 0.56f),
                        size = Size(radius * 2f, radius * 1.12f),
                    )
                }
            } else {
                drawCircle(base, radius, c)
            }
            if (number in 1..15) {
                drawCircle(PoolColors.BallWhite, radius * 0.51f, c)
            }
            // 玻璃质感：左上方高光 + 右下方暗部
            val all = Path().apply { addOval(Rect(c.x - radius, c.y - radius, c.x + radius, c.y + radius)) }
            clipPath(all) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color.White.copy(alpha = 0.40f),
                            0.32f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.38f),
                        ),
                        center = Offset(c.x - radius * 0.30f, c.y - radius * 0.36f),
                        radius = radius * 1.55f,
                    ),
                    radius = radius,
                    center = c,
                )
            }
        }
        if (number in 1..15) {
            val fs = (size.value * 0.35f).sp
            Text(
                text = number.toString(),
                color = Color(0xFF141518),
                fontSize = fs,
                lineHeight = fs,
                fontWeight = FontWeight.Bold,
                fontFamily = DisplayFont,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 54.dp,
    fontSize: TextUnit = 16.sp,
    corner: Dp = 18.dp,
    contentColor: Color = Color(0xFF1B280D),
    gradient: List<Color> = listOf(PoolColors.GoldBright, PoolColors.Gold, PoolColors.GoldDeep),
) {
    val shape = RoundedCornerShape(corner)
    val brush = if (enabled) Brush.horizontalGradient(gradient) else Brush.horizontalGradient(listOf(Color(0xFF38473F), Color(0xFF2A3831)))
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(brush)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) contentColor else PoolColors.TextTertiary,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    fontSize: TextUnit = 14.sp,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(Color(0x9910261C))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) PoolColors.Gold else PoolColors.TextTertiary,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color(0xB30B1F17))
            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = PoolColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.1.sp,
        modifier = modifier,
    )
}

/** 统一弹窗外壳：暗色卡片 + 金色描边 + 顶部标题与圆形关闭按钮；内容区为 ColumnScope。 */
@Composable
fun PoolDialogSurface(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val closeLabel = stringResource(R.string.cd_close)
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                    .clickable(interactionSource = cardInteraction, indication = null, onClick = {}),
                shape = RoundedCornerShape(26.dp),
                color = PoolColors.Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, PoolColors.Gold.copy(alpha = 0.28f)),
                shadowElevation = 18.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            color = PoolColors.TextPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = TitleSerif,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.06f))
                                .clickable(role = Role.Button, onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = closeLabel,
                                tint = PoolColors.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    content()
                }
            }
        }
    }
}

@Composable
fun SettingsDialog(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    fun pickLanguage(tag: String) {
        if (tag == settings.language) return
        onUpdate(settings.copy(language = tag))
        context.findActivity()?.recreate()
    }
    PoolDialogSurface(title = stringResource(R.string.settings_title), onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            SectionLabel(stringResource(R.string.settings_theme))
            Spacer(Modifier.height(8.dp))
            ThemePicker(selected = settings.theme, onPick = { onUpdate(settings.copy(theme = it)) })
            Spacer(Modifier.height(16.dp))
            SectionLabel(stringResource(R.string.settings_language))
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LanguagePill(
                    text = stringResource(R.string.settings_language_system),
                    selected = settings.language == AppLocaleTags.SYSTEM,
                    onClick = { pickLanguage(AppLocaleTags.SYSTEM) },
                    modifier = Modifier.weight(1f),
                )
                LanguagePill(
                    text = stringResource(R.string.settings_language_en),
                    selected = settings.language == AppLocaleTags.EN,
                    onClick = { pickLanguage(AppLocaleTags.EN) },
                    modifier = Modifier.weight(1f),
                )
                LanguagePill(
                    text = stringResource(R.string.settings_language_zh),
                    selected = settings.language == AppLocaleTags.ZH,
                    onClick = { pickLanguage(AppLocaleTags.ZH) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(16.dp))
            SettingSwitchRow(
                title = stringResource(R.string.settings_sound),
                desc = stringResource(R.string.settings_sound_desc),
                checked = settings.soundEnabled,
                onCheckedChange = { onUpdate(settings.copy(soundEnabled = it)) },
            )
            Spacer(Modifier.height(10.dp))
            SettingSwitchRow(
                title = stringResource(R.string.settings_guide),
                desc = stringResource(R.string.settings_guide_desc),
                checked = settings.guideEnabled,
                onCheckedChange = { onUpdate(settings.copy(guideEnabled = it)) },
            )
        }
    }
}

@Composable
private fun ThemePicker(selected: String, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TableTheme.entries.chunked(2).forEach { rowThemes ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowThemes.forEach { theme ->
                    val isSelected = selected == theme.id
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(shape)
                            .background(if (isSelected) PoolColors.Gold else Color(0xFF123024))
                            .border(1.dp, if (isSelected) Color.Transparent else Color.White.copy(alpha = 0.08f), shape)
                            .clickable(role = Role.RadioButton) { onPick(theme.id) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(theme.feltColor))
                                .border(3.dp, Color(theme.woodColor), CircleShape),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = stringResource(themeLabel(theme)),
                            color = if (isSelected) PoolColors.Ink else PoolColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (rowThemes.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun themeLabel(theme: TableTheme): Int = when (theme) {
    TableTheme.CLASSIC -> R.string.theme_classic
    TableTheme.MIDNIGHT -> R.string.theme_midnight
    TableTheme.NEON -> R.string.theme_neon
    TableTheme.CHERRY -> R.string.theme_cherry
}

@Composable
private fun LanguagePill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(if (selected) PoolColors.Gold else Color(0xFF123024))
            .border(1.dp, if (selected) Color.Transparent else Color.White.copy(alpha = 0.08f), shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) PoolColors.Ink else PoolColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SettingSwitchRow(title: String, desc: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x66153024))
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = PoolColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(desc, color = PoolColors.TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PoolColors.Ink,
                checkedTrackColor = PoolColors.Gold,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = PoolColors.TextSecondary,
                uncheckedTrackColor = Color(0xFF1D3A2E),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun RulesDialog(onDismiss: () -> Unit) {
    PoolDialogSurface(
        title = stringResource(R.string.rules_title),
        onDismiss = onDismiss,
        modifier = Modifier.fillMaxHeight(0.86f),
        fillHeight = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 22.dp),
        ) {
            RuleSection(stringResource(R.string.rules_goal_title), stringResource(R.string.rules_goal_body))
            RuleSection(stringResource(R.string.rules_controls_title), stringResource(R.string.rules_controls_body))
            RuleSection(stringResource(R.string.rules_fouls_title), stringResource(R.string.rules_fouls_body))
            RuleSection(stringResource(R.string.rules_spin_title), stringResource(R.string.rules_spin_body))
        }
    }
}

@Composable
private fun RuleSection(title: String, body: String) {
    Text(text = title, color = PoolColors.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    Text(
        text = body,
        color = PoolColors.TextPrimary.copy(alpha = 0.86f),
        fontSize = 13.sp,
        lineHeight = 20.sp,
    )
    Spacer(Modifier.height(18.dp))
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmText: String,
    cancelText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
) {
    PoolDialogSurface(title = title, onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 18.dp)) {
            Text(
                text = body,
                color = PoolColors.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 21.sp,
            )
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    text = cancelText,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                GradientButton(
                    text = confirmText,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    height = 48.dp,
                    fontSize = 14.sp,
                    gradient = if (danger) listOf(Color(0xFFF0A49B), PoolColors.Danger, PoolColors.DangerDeep)
                    else listOf(PoolColors.GoldBright, PoolColors.Gold, PoolColors.GoldDeep),
                    contentColor = if (danger) Color(0xFF2A0B08) else Color(0xFF1B280D),
                )
            }
        }
    }
}

/** 把结构化对局记录格式化为当前语言文案（仅可在 @Composable 中调用）。 */
@Composable
fun noticeText(n: Notice): String {
    val you = stringResource(R.string.player_you)
    val ai = stringResource(R.string.player_ai)
    val actor = if (n.actor == Players.AI) ai else you
    return when (n.type) {
        NoticeType.POT -> stringResource(R.string.notice_pot, actor, n.a)
        NoticeType.FOUL_SCRATCH -> stringResource(R.string.notice_foul_scratch, actor)
        NoticeType.FOUL_ILLEGAL_BREAK -> stringResource(R.string.notice_foul_illegal_break, actor)
        NoticeType.FOUL_NO_BALL_HIT -> stringResource(R.string.notice_foul_no_hit, actor)
        NoticeType.FOUL_WRONG_FIRST -> stringResource(R.string.notice_foul_wrong_first, actor)
        NoticeType.FOUL_NO_RAIL -> stringResource(R.string.notice_foul_no_rail, actor)
        NoticeType.BREAK_EIGHT_RESPOT -> stringResource(R.string.notice_break_eight_respot)
        NoticeType.CONTINUE_TURN -> stringResource(R.string.notice_continue, actor)
        NoticeType.TURN_PASSES -> if (n.actor == Players.HUMAN) stringResource(R.string.hud_turn_you) else stringResource(R.string.hud_turn_ai)
        NoticeType.BALL_IN_HAND -> stringResource(R.string.notice_ball_in_hand, actor)
        NoticeType.GROUP_ASSIGNED -> {
            val group = if (n.a == 1) stringResource(R.string.hud_group_stripes) else stringResource(R.string.hud_group_solids)
            stringResource(R.string.notice_group_assigned, actor, group)
        }
        NoticeType.WIN_EIGHT -> stringResource(R.string.notice_win_eight, actor)
        NoticeType.LOSE_EARLY_EIGHT -> stringResource(R.string.notice_lose_early_eight, actor)
        NoticeType.LOSE_EIGHT_WITH_LAST -> stringResource(R.string.notice_lose_eight_with_last, actor)
        NoticeType.LOSE_EIGHT_ON_FOUL -> stringResource(R.string.notice_lose_eight_on_foul, actor)
        NoticeType.PRACTICE_CUE_SCRATCH -> stringResource(R.string.notice_practice_scratch)
        NoticeType.PRACTICE_CONTINUE -> stringResource(R.string.notice_practice_continue)
        NoticeType.PRACTICE_ALL_CLEARED -> stringResource(R.string.notice_practice_cleared)
        NoticeType.PLACED_CUE -> ""
    }
}
