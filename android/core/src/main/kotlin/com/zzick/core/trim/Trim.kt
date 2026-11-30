package com.zzick.core.trim

import com.zzick.core.tracking.Fuse
import kotlin.math.abs

/** 원본 시간축(µs)의 자를 구간. end는 포함. */
data class TrimWindow(val startUs: Long, val endUs: Long) {
    val durationUs get() = endUs - startUs
}

/**
 * 자동 트리밍 제안(사용자 요청, 0.4.11):
 * - 시작: 등반자가 처음 잡힌 순간. '첫 홀드 잡기'는 지금 분석 데이터(몸통·몸 박스)로 믿을 만하게 못 찾아
 *   (점검 영상에서 처음 잡힌 뒤 0.8~3.5초) 앞 여유만 없앴다 — 등반을 잘라먹지 않는 쪽.
 * - 끝: 탑 + 1초. 탑 = 몸 박스 위쪽(손 끝)이 가장 높은 높이에서 [TOP_ZONE] 안에 마지막으로 있던 순간 —
 *   탑에 매달려 있거나 탑 근처에서 옆으로 이어 가는 구간은 남기고, 내려오는(다운클라이밍) 구간은 자른다.
 *   그 1초 안에 떨어지기 시작하면 착지 + 1초까지(사용자 선택: 떨어지는 장면 포함).
 * - 카메라 앞을 지나가는 사람(들어오고 나갈 때의 등반자 포함)은 크게 찍혀 높아 보이므로 탑 후보에서 뺀다:
 *   몸 크기가 평소와 다르거나, 1초 안에 크기가 크게 바뀌거나, 화면 가장자리에 걸린 프레임.
 * 기준은 점검 영상 89개를 장면으로 확인해 정했다.
 */
object Trim {
    private const val POST_S = 1.0
    private const val MIN_SPAN_S = 2.0
    private const val TOP_ZONE = 0.1 // 화면 높이 비율 — 몸 길이의 약 1/3
    private const val SIZE_LO = 0.6
    private const val SIZE_HI = 1.5
    private const val STEADY_S = 1.0
    private const val STEADY_TOL = 0.35
    private const val EDGE = 0.03
    private const val SMOOTH = 4 // 몸 위쪽 높이를 앞뒤 이만큼 프레임의 중앙값으로
    private const val FALL_STEP_S = 0.33
    private const val FALL_DROP = 0.05 // FALL_STEP_S 동안 몸통이 이만큼(화면 높이 비율) 내려가면 떨어지는 중

    /**
     * @param body 프레임별 몸 박스 [x0, y0, x1, y1](원본 픽셀), @param track 프레임별 몸통 중심 [x, y](원본 픽셀).
     */
    fun suggest(
        source: IntArray,
        ptsUs: LongArray,
        body: Array<DoubleArray>,
        track: Array<DoubleArray>,
        frameW: Double,
        frameH: Double,
    ): TrimWindow {
        val whole = TrimWindow(ptsUs.first(), ptsUs.last())
        val first = source.indexOfFirst { it != Fuse.HOLD }
        val last = source.indexOfLast { it != Fuse.HOLD }
        if (first < 0 || ptsUs[last] - ptsUs[first] < us(MIN_SPAN_S)) return whole // 너무 짧으면 오검출일 수 있어 자르지 않는다
        val startUs = ptsUs[first]
        val fallback = TrimWindow(startUs, minOf(whole.endUs, ptsUs[last] + us(1.5)))
        val fps = (ptsUs.size - 1) * 1_000_000.0 / (ptsUs.last() - ptsUs.first())
        val top = topIndex(source, body, frameW, frameH, fps) ?: return fallback
        val endUs = minOf(whole.endUs, endAfter(top, source, ptsUs, track, frameH, fps))
        return if (endUs - startUs < us(MIN_SPAN_S)) fallback else TrimWindow(startUs, endUs)
    }

    /** 탑에 마지막으로 있던 프레임. 탑 후보가 없으면 null. */
    private fun topIndex(source: IntArray, body: Array<DoubleArray>, frameW: Double, frameH: Double, fps: Double): Int? {
        val n = source.size
        val has = BooleanArray(n) { source[it] != Fuse.HOLD && !body[it][1].isNaN() && !body[it][3].isNaN() }
        val height = DoubleArray(n) { if (has[it]) body[it][3] - body[it][1] else Double.NaN }
        val seen = height.filterIndexed { i, _ -> has[i] }
        if (seen.isEmpty()) return null
        val usual = seen.sorted()[seen.size / 2]
        val w = (fps * STEADY_S).toInt()
        val edge = EDGE * frameH
        fun onWall(i: Int): Boolean {
            val h = height[i]
            if (h < SIZE_LO * usual || h > SIZE_HI * usual) return false
            val (x0, _, x1, y1) = body[i]
            if (x0 <= edge || x1 >= frameW - edge || y1 >= frameH - edge) return false
            var count = 0
            for (j in maxOf(0, i - w)..minOf(n - 1, i + w)) {
                if (!has[j]) continue
                if (abs(height[j] - h) > STEADY_TOL * h) return false
                count++
            }
            return count >= w
        }
        val ok = BooleanArray(n) { has[it] && onWall(it) }
        val smooth = DoubleArray(n) { i ->
            if (!ok[i]) Double.NaN
            else (maxOf(0, i - SMOOTH)..minOf(n - 1, i + SMOOTH)).filter { ok[it] }.map { body[it][1] }.sorted().let { it[it.size / 2] }
        }
        val highest = smooth.filter { !it.isNaN() }.minOrNull() ?: return null
        return (n - 1 downTo 0).first { ok[it] && smooth[it] <= highest + TOP_ZONE * frameH }
    }

    /**
     * 탑 + 1초. 그 안에 떨어지기 시작하면 착지(몸통이 더 내려가지 않는 순간) + 1초.
     * 떨어질 때는 흔들려 포즈가 끊기기 쉬워(HOLD) 끊긴 구간은 건너 다음에 잡힌 위치와 비교하고, 끊긴 동안은 떨어지는 중으로 본다.
     */
    private fun endAfter(top: Int, source: IntArray, ptsUs: LongArray, track: Array<DoubleArray>, frameH: Double, fps: Double): Long {
        val n = source.size
        val step = maxOf(1, (fps * FALL_STEP_S).toInt())
        fun falling(i: Int): Boolean {
            if (source[i] == Fuse.HOLD) return false
            var j = i + step
            while (j < n && source[j] == Fuse.HOLD) j++
            return j < n && track[j][1] - track[i][1] > FALL_DROP * frameH
        }
        val end = ptsUs[top] + us(POST_S)
        var i = top
        while (i < n && ptsUs[i] <= end && !falling(i)) i++
        if (i >= n || ptsUs[i] > end) return end
        while (i < n && (source[i] == Fuse.HOLD || falling(i))) i++
        return if (i < n) maxOf(end, ptsUs[i] + us(POST_S)) else ptsUs.last()
    }

    private fun us(seconds: Double) = (seconds * 1_000_000).toLong()
}
