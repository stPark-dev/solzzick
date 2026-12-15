package com.zzick.core.overlay

/** 인트로의 난이도 모양(사용자 요청: 동그라미와 하트 중 선택). */
enum class IntroShape(val label: String) {
    DOT("동그라미"),
    HEART("하트"),
}

/** 인트로 숫자 글꼴(앱에 넣은 OFL 글꼴). */
enum class IntroFont(val label: String) {
    ROUND("둥근"),
    HAND("손글씨"),
    DISPLAY("두꺼운"),
}

data class IntroCount(val grade: Grade, val count: Int)

/**
 * 처음 3초 동안 영상 위에 "⚫×5 🔴×6"처럼 오늘 푼 난이도와 개수를 보여주는 인트로(사용자 요청).
 * 영상마다 넣거나 뺀다. 위치(x, y: 블록 가운데, 화면 비율)와 크기는 미리보기에서 끌고 벌려 정한다.
 */
data class Intro(
    val enabled: Boolean = false,
    val counts: List<IntroCount> = emptyList(),
    val shape: IntroShape = IntroShape.DOT,
    val font: IntroFont = IntroFont.ROUND,
    val x: Double = 0.5,
    val y: Double = 0.25,
    val scale: Double = 1.0,
) {
    /** 결과 영상에 넣을지: 켜져 있고 센 게 있을 때만. */
    val shown: Boolean get() = enabled && counts.isNotEmpty()

    fun countOf(grade: Grade): Int = counts.firstOrNull { it.grade == grade }?.count ?: 0

    /** 개수 바꾸기. 0 이하면 빼고, 새 난이도는 맨 뒤에(넣은 순서대로 보인다). */
    fun withCount(grade: Grade, count: Int): Intro {
        val n = count.coerceAtMost(MAX_COUNT)
        val rest = counts.filter { it.grade != grade }
        if (n <= 0) return copy(counts = rest)
        val i = counts.indexOfFirst { it.grade == grade }
        val updated = if (i < 0) counts + IntroCount(grade, n) else counts.toMutableList().also { it[i] = IntroCount(grade, n) }
        return copy(counts = updated.toList())
    }

    /** 켜고 끄기. 센 게 없이 켜면 검정 1개로 시작해 바로 보이게(사용자 피드백). 끄면 개수는 남긴다. */
    fun turnedOn(on: Boolean) = copy(enabled = on, counts = if (on && counts.isEmpty()) listOf(IntroCount(Grade.BLACK, 1)) else counts)

    fun movedBy(dx: Double, dy: Double) = copy(x = (x + dx).coerceIn(0.0, 1.0), y = (y + dy).coerceIn(0.0, 1.0))

    fun scaledBy(f: Double) = copy(scale = (scale * f).coerceIn(MIN_SCALE, MAX_SCALE))

    /** w×h 화면에서 bw×bh 블록의 왼쪽 위. 가운데를 (x, y)에 두되 화면 밖으로 나가지 않게. */
    fun place(w: Double, h: Double, bw: Double, bh: Double): Pair<Double, Double> =
        (x * w - bw / 2).coerceIn(0.0, maxOf(0.0, w - bw)) to (y * h - bh / 2).coerceIn(0.0, maxOf(0.0, h - bh))

    /** 화면 밖으로 밀려 그려진 자리로 가운데를 맞춘다(끝까지 끈 뒤 반대로 끌면 바로 움직이게). */
    fun settled(w: Double, h: Double, bw: Double, bh: Double): Intro {
        val (left, top) = place(w, h, bw, bh)
        return copy(x = (left + bw / 2) / w, y = (top + bh / 2) / h)
    }

    companion object {
        const val DURATION_US = 3_000_000L
        const val MAX_COUNT = 99
        const val MIN_SCALE = 0.5
        const val MAX_SCALE = 3.0
    }
}

/** 렌더러가 넘기는 pts로 인트로의 투명도를 정한다. 첫 프레임부터 3초만 보인다(pts가 0부터든 원래 시간축이든). */
class IntroClock {
    private var anchor = Long.MIN_VALUE

    fun alphaAt(ptsUs: Long): Float {
        if (anchor == Long.MIN_VALUE) anchor = ptsUs
        return if (ptsUs - anchor < Intro.DURATION_US) 1f else 0f
    }
}
