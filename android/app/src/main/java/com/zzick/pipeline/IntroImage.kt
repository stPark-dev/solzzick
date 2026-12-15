package com.zzick.pipeline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.zzick.R
import com.zzick.core.overlay.Grade
import com.zzick.core.overlay.Intro
import com.zzick.core.overlay.IntroFont
import com.zzick.core.overlay.IntroShape
import kotlin.math.ceil
import kotlin.math.min

/**
 * 인트로 "⚫×5 🔴×6"을 그린다. 난이도는 이모지 글자가 아니라 색 도형(동그라미·하트)으로 — 옛 안드로이드 글꼴에 없는 이모지가 □로 새겨지지 않게.
 * 숫자는 흰 글자에 검은 테두리(어떤 벽 색 위에서도 읽히게). 미리보기(block)와 렌더(frame)가 같은 그림을 쓴다.
 */
object IntroImage {
    /** 크기 1배일 때 글자 크기(화면 짧은 변 대비) */
    private const val BASE_TEXT = 0.11f
    /** 블록이 화면 폭을 넘지 않게(여백 포함) */
    private const val MAX_WIDTH = 0.95f

    private val fonts = HashMap<IntroFont, Typeface>()

    fun typeface(context: Context, font: IntroFont): Typeface = synchronized(fonts) {
        fonts.getOrPut(font) {
            val res = when (font) {
                IntroFont.ROUND -> R.font.intro_round
                IntroFont.HAND -> R.font.intro_hand
                IntroFont.DISPLAY -> R.font.intro_display
            }
            ResourcesCompat.getFont(context, res) ?: Typeface.DEFAULT_BOLD
        }
    }

    /** 곱하기 기호: 그 글꼴에 ×가 없으면 같은 글꼴의 x(다른 글꼴로 대신 그리면 숫자와 굵기·높이가 어긋난다). */
    fun times(font: IntroFont): String = if (font == IntroFont.DISPLAY) "×" else "x"

    /** 인트로 블록만(출력 픽셀 크기, intro.scale 반영). 넣지 않으면 null. */
    fun block(context: Context, intro: Intro, outW: Int, outH: Int): Bitmap? {
        if (!intro.shown) return null
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typeface(context, intro.font)
            textSize = min(outW, outH) * BASE_TEXT * intro.scale.toFloat()
        }
        val labels = intro.counts.map { "${times(intro.font)}${it.count}" }
        fun width(): Float {
            val s = text.textSize
            return labels.sumOf { (s * ICON + s * GAP + text.measureText(it)).toDouble() }.toFloat() + s * BETWEEN * (labels.size - 1) + 2 * s * STROKE
        }
        // 난이도가 많아 화면 폭을 넘으면 줄인다
        width().let { w -> if (w > outW * MAX_WIDTH) text.textSize *= outW * MAX_WIDTH / w }
        val s = text.textSize
        val fm = text.fontMetrics
        val pad = s * STROKE
        val icon = s * ICON
        val h = maxOf(icon, fm.descent - fm.ascent) + 2 * pad
        val bmp = Bitmap.createBitmap(ceil(width()).toInt().coerceAtLeast(1), ceil(h).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val outline = Paint(text).apply {
            style = Paint.Style.STROKE
            strokeWidth = pad * 2 // 가운데 기준이라 바깥으로 pad만큼
            strokeJoin = Paint.Join.ROUND
            color = Color.BLACK
        }
        val fill = Paint(text).apply { color = Color.WHITE }
        val cy = h / 2
        val baseline = cy - (fm.ascent + fm.descent) / 2
        var x = pad
        for ((i, c) in intro.counts.withIndex()) {
            drawIcon(canvas, intro.shape, c.grade, x, cy - icon / 2, icon)
            x += icon + s * GAP
            canvas.drawText(labels[i], x, baseline, outline)
            canvas.drawText(labels[i], x, baseline, fill)
            x += text.measureText(labels[i]) + s * BETWEEN
        }
        return bmp
    }

    /** 출력 프레임 크기의 투명 그림에 블록을 제자리에. 넣지 않으면 null. */
    fun frame(context: Context, intro: Intro, outW: Int, outH: Int): Bitmap? {
        val b = block(context, intro, outW, outH) ?: return null
        val (left, top) = intro.place(outW.toDouble(), outH.toDouble(), b.width.toDouble(), b.height.toDouble())
        return Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(b, left.toFloat(), top.toFloat(), null) }
    }

    /** 난이도 색 도형 — 왼쪽 위가 밝은 입체감, 검정·흰색도 보이게 테두리. */
    fun drawIcon(canvas: Canvas, shape: IntroShape, grade: Grade, left: Float, top: Float, size: Float) {
        val path = when (shape) {
            IntroShape.DOT -> Path().apply { addCircle(left + size / 2, top + size / 2, size * 0.46f, Path.Direction.CW) }
            IntroShape.HEART -> Path(OverlayImage.HEART).apply {
                // 0..1 상자의 하트(0.15~0.95)를 아이콘 가운데로
                transform(Matrix().apply { setScale(size * 1.1f, size * 1.1f); postTranslate(left - size * 0.05f, top - size * 0.2f) })
            }
        }
        val light = ColorUtils.blendARGB(grade.argb, Color.WHITE, 0.45f)
        val dark = ColorUtils.blendARGB(grade.argb, Color.BLACK, 0.3f)
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(left + size * 0.35f, top + size * 0.3f, size * 0.75f, intArrayOf(light, grade.argb, dark), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        })
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = size * 0.05f
            color = Color.argb(170, 0, 0, 0)
        })
    }

    // 글자 크기 대비 비율
    private const val ICON = 0.95f
    private const val GAP = 0.1f
    private const val BETWEEN = 0.45f
    private const val STROKE = 0.12f
}
