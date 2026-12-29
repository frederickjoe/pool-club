package com.hfq.poolball.data

import android.graphics.Color

/** 球桌/球杆视觉主题；只影响渲染配色，不改变物理与规则。 */
enum class TableTheme(
    val id: String,
    val feltColor: Int,
    val woodColor: Int,
) {
    CLASSIC("classic", Color.rgb(18, 104, 70), Color.rgb(54, 36, 27)),
    MIDNIGHT("midnight", Color.rgb(22, 68, 140), Color.rgb(40, 28, 24)),
    NEON("neon", Color.rgb(44, 26, 108), Color.rgb(28, 24, 42)),
    CHERRY("cherry", Color.rgb(112, 32, 42), Color.rgb(86, 36, 26));

    companion object {
        fun fromId(id: String?): TableTheme = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}
