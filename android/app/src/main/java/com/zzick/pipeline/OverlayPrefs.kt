package com.zzick.pipeline

import android.content.Context
import com.zzick.core.overlay.Corner
import com.zzick.core.overlay.Grade
import com.zzick.core.overlay.Intro
import com.zzick.core.overlay.IntroCount
import com.zzick.core.overlay.IntroFont
import com.zzick.core.overlay.IntroShape
import com.zzick.core.overlay.OverlayInfo

/**
 * 암장 이름·날짜 표시 여부·구석은 다음 영상에도 그대로(같은 날 같은 암장에서 여러 개 찍으니까). 난이도는 문제마다 달라 기억하지 않는다.
 * 인트로는 개수·모양·글꼴·위치·크기를 기억하고, 넣을지는 영상마다 새로 고른다.
 */
class OverlayPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("overlay", Context.MODE_PRIVATE)

    fun load() = OverlayInfo(
        gym = prefs.getString(GYM, "").orEmpty(),
        showDate = prefs.getBoolean(DATE, false),
        corner = prefs.getString(CORNER, null)?.let { name -> Corner.entries.firstOrNull { it.name == name } } ?: Corner.BOTTOM_LEFT,
        intro = loadIntro(),
    )

    private fun loadIntro(): Intro {
        val d = Intro()
        val counts = prefs.getString(INTRO_COUNTS, "").orEmpty().split(',').mapNotNull { e ->
            val (g, n) = e.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            Grade.entries.firstOrNull { it.name == g }?.let { grade -> n.toIntOrNull()?.let { IntroCount(grade, it) } }
        }
        return d.copy(
            counts = counts,
            shape = IntroShape.entries.firstOrNull { it.name == prefs.getString(INTRO_SHAPE, null) } ?: d.shape,
            font = IntroFont.entries.firstOrNull { it.name == prefs.getString(INTRO_FONT, null) } ?: d.font,
            x = prefs.getString(INTRO_X, null)?.toDoubleOrNull()?.takeIf { it in 0.0..1.0 } ?: d.x,
            y = prefs.getString(INTRO_Y, null)?.toDoubleOrNull()?.takeIf { it in 0.0..1.0 } ?: d.y,
            scale = prefs.getString(INTRO_SCALE, null)?.toDoubleOrNull()?.takeIf { it in Intro.MIN_SCALE..Intro.MAX_SCALE } ?: d.scale,
        )
    }

    fun save(o: OverlayInfo) {
        val i = o.intro
        prefs.edit().putString(GYM, o.gym).putBoolean(DATE, o.showDate).putString(CORNER, o.corner.name)
            .putString(INTRO_COUNTS, i.counts.joinToString(",") { "${it.grade.name}:${it.count}" })
            .putString(INTRO_SHAPE, i.shape.name).putString(INTRO_FONT, i.font.name)
            .putString(INTRO_X, i.x.toString()).putString(INTRO_Y, i.y.toString()).putString(INTRO_SCALE, i.scale.toString())
            .apply()
    }

    private companion object {
        const val GYM = "gym"
        const val DATE = "show_date"
        const val CORNER = "corner"
        const val INTRO_COUNTS = "intro_counts"
        const val INTRO_SHAPE = "intro_shape"
        const val INTRO_FONT = "intro_font"
        const val INTRO_X = "intro_x"
        const val INTRO_Y = "intro_y"
        const val INTRO_SCALE = "intro_scale"
    }
}
