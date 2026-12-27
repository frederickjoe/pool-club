package com.hfq.poolball.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.hfq.poolball.R

/** 球面号码与英文标题使用的打包衬线字体。 */
val DisplayFont = FontFamily(Font(R.font.display_serif, FontWeight.Bold))
val TitleSerif = FontFamily.Serif

object PoolColors {
    val BgTop = Color(0xFF071A13)
    val BgMid = Color(0xFF0A241A)
    val BgDeep = Color(0xFF04100C)
    val Panel = Color(0xFF0B2118)
    val PanelLight = Color(0xFF143528)
    val PanelGlass = Color(0xE60A1E16)
    val CardGlass = Color(0xB30B2118)
    val Gold = Color(0xFFEBCB83)
    val GoldBright = Color(0xFFF8E3B0)
    val GoldDeep = Color(0xFFC69F4A)
    val Felt = Color(0xFF1B7A52)
    val AccentGreen = Color(0xFF62D49B)
    val AccentBlue = Color(0xFF6FC3FF)
    val Danger = Color(0xFFE07A72)
    val DangerDeep = Color(0xFFC4554D)
    val TextPrimary = Color(0xFFF4EBD8)
    val TextSecondary = Color(0xFFA6BDB0)
    val TextTertiary = Color(0xFF6F8A7C)
    val BallWhite = Color(0xFFF7F2E6)
    val Ink = Color(0xFF0D1B15)
}

private val scheme = darkColorScheme(
    primary = PoolColors.Gold,
    onPrimary = Color(0xFF241A05),
    secondary = PoolColors.GoldDeep,
    onSecondary = Color(0xFF241A05),
    background = PoolColors.BgDeep,
    onBackground = PoolColors.TextPrimary,
    surface = PoolColors.Panel,
    onSurface = PoolColors.TextPrimary,
    surfaceVariant = PoolColors.PanelLight,
    onSurfaceVariant = PoolColors.TextSecondary,
    error = PoolColors.Danger,
    onError = Color(0xFF2B0806),
)

private val typography = Typography(
    titleLarge = TextStyle(fontFamily = TitleSerif, fontWeight = FontWeight.Bold, fontSize = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
)

@Composable
fun PoolTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}

/** 1~15 号球颜色；母球为 0 返回象牙白。 */
fun ballColor(id: Int): Color = when (id) {
    0 -> Color(0xFFF6F1E4)
    1, 9 -> Color(0xFFF2C21A)
    2, 10 -> Color(0xFF1F5EC4)
    3, 11 -> Color(0xFFD63028)
    4, 12 -> Color(0xFF6A2A94)
    5, 13 -> Color(0xFFEE7C1A)
    6, 14 -> Color(0xFF1C884A)
    7, 15 -> Color(0xFF8A1C2A)
    else -> Color(0xFF17191C)
}

fun isStripeBall(id: Int): Boolean = id in 9..15
