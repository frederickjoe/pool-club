package com.hfq.poolball.data

import android.graphics.Color

/** 球桌/球杆视觉主题；只影响渲染配色，不改变物理与规则。 */
enum class TableTheme(
    val id: String,
    val feltColor: Int,
    val woodColor: Int,
) {
    CLASSIC("classic", Color.rgb(18, 104, 70), Color.rgb(54, 36, 27)),
    MIDNIGHT("midnight", Color.rgb(30, 58, 98), Color.rgb(42, 32, 28)),
    NEON("neon", Color.rgb(48, 40, 70), Color.rgb(36, 32, 44)),
    CHERRY("cherry", Color.rgb(84, 34, 38), Color.rgb(74, 36, 28));

    companion object {
        fun fromId(id: String?): TableTheme = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}
