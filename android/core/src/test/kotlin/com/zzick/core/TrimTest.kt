package com.zzick.core

import com.zzick.core.render.FrameIndexMap
import com.zzick.core.tracking.Fuse.HOLD
import com.zzick.core.tracking.Fuse.INTERP
import com.zzick.core.tracking.Fuse.POSE
import com.zzick.core.trim.Trim
import com.zzick.core.trim.TrimWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SIZE = 1000.0

class TrimTest {
    private val fps = 30.0
    private fun pts(n: Int) = LongArray(n) { (it * 1_000_000L / fps).toLong() }

    /**
     * 가짜 등반 영상(1000×1000, 30fps). 구간마다 몸 박스 위쪽(손 끝) 높이를 from→to로 옮긴다(화면 높이 비율).
     * 등반자 몸 높이는 0.3, 사람 없는 구간은 HOLD. near면 카메라 바로 앞을 지나는 사람(크고 화면 아래에 걸림).
     */
    private class Phase(val seconds: Double, val from: Double, val to: Double, val visible: Boolean = true, val near: Boolean = false)
    private class Clip(val src: IntArray, val pts: LongArray, val body: Array<DoubleArray>, val track: Array<DoubleArray>) {
        fun suggest() = Trim.suggest(src, pts, body, track, SIZE, SIZE)
        fun us(seconds: Double) = (seconds * 1_000_000).toLong()
    }
    private fun clip(vararg phases: Phase): Clip {
        val src = ArrayList<Int>(); val body = ArrayList<DoubleArray>(); val track = ArrayList<DoubleArray>()
        for (ph in phases) {
            val n = (ph.seconds * fps).toInt()
            for (k in 0 until n) {
                val top = (ph.from + (ph.to - ph.from) * k / n) * SIZE
                val (h, x0) = if (ph.near) 0.9 * SIZE to 0.2 * SIZE else 0.3 * SIZE to 0.45 * SIZE
                src += if (!ph.visible) HOLD else listOf(POSE, INTERP, INTERP)[k % 3]
                body += doubleArrayOf(x0, top, x0 + 0.1 * SIZE, top + h)
                track += doubleArrayOf(x0 + 0.05 * SIZE, top + 0.12 * SIZE)
            }
        }
        return Clip(src.toIntArray(), pts(src.size), body.toTypedArray(), track.toTypedArray())
    }
    private fun assertNear(expectedUs: Long, actualUs: Long, tolUs: Long = 150_000L) =
        assertTrue("기대 ${expectedUs / 1e6}s, 실제 ${actualUs / 1e6}s", kotlin.math.abs(expectedUs - actualUs) <= tolUs)

    @Test
    fun startsWhenTheClimberFirstAppears() {
        // 사용자 요청: 시작은 등반자가 처음 잡힌 순간(앞 여유 없음)
        val c = clip(Phase(3.0, 0.6, 0.6, visible = false), Phase(10.0, 0.6, 0.2), Phase(0.5, 0.2, 0.65), Phase(3.0, 0.65, 0.65))
        assertEquals(c.pts[90], c.suggest().startUs)
    }

    @Test
    fun endsOneSecondAfterTheTopWhenTheClimberDownclimbs() {
        // 탑(0.2)에서 천천히 내려옴: 탑 근처(0.1 안)를 마지막으로 벗어나는 순간 + 1초에서 끝 — 내려오는 장면은 자른다
        val c = clip(Phase(10.0, 0.6, 0.2), Phase(8.0, 0.2, 0.6), Phase(3.0, 0.6, 0.6))
        assertNear(c.us(10.0 + 2.0 + 1.0), c.suggest().endUs)
    }

    @Test
    fun fallRightAfterTheTopKeepsTheLanding() {
        // 사용자 선택: 탑 바로 뒤에 떨어지면 착지 + 1초까지
        val c = clip(Phase(10.0, 0.6, 0.2), Phase(0.6, 0.2, 0.65), Phase(4.0, 0.65, 0.65))
        assertNear(c.us(10.6 + 1.0), c.suggest().endUs)
    }

    @Test
    fun landingIsKeptWhenTrackingDropsOutDuringTheFall() {
        // 떨어질 때는 흔들려 포즈가 끊기기 쉽다(리뷰 지적) — 끊긴 동안도 떨어지는 중으로 보고 착지 + 1초까지
        val c = clip(Phase(10.0, 0.6, 0.2), Phase(0.2, 0.2, 0.3), Phase(0.4, 0.3, 0.6, visible = false), Phase(4.0, 0.6, 0.6))
        assertNear(c.us(10.6 + 1.0), c.suggest().endUs, tolUs = 400_000L)
    }

    @Test
    fun personWalkingPastTheCameraIsNotTheTop() {
        // 내려와서 카메라 쪽으로 걸어 나오면 크게 찍혀 화면 위까지 닿는다 — 탑으로 치지 않는다
        val c = clip(Phase(10.0, 0.6, 0.2), Phase(0.6, 0.2, 0.65), Phase(2.0, 0.65, 0.65), Phase(2.0, 0.0, 0.0, near = true))
        assertNear(c.us(10.6 + 1.0), c.suggest().endUs)
    }

    @Test
    fun traverseJustBelowTheTopIsKept() {
        // 높이 올라간 뒤 탑 근처에서 옆으로 이어 가는 문제(20260705_140255) — 그 구간을 자르지 않는다
        val c = clip(Phase(10.0, 0.6, 0.2), Phase(8.0, 0.28, 0.28), Phase(0.6, 0.28, 0.7), Phase(3.0, 0.7, 0.7))
        assertNear(c.us(18.6 + 1.0), c.suggest().endUs)
    }

    @Test
    fun endIsClampedToTheVideo() {
        val c = clip(Phase(10.0, 0.6, 0.2), Phase(0.5, 0.2, 0.2))
        assertEquals(c.pts.last(), c.suggest().endUs)
    }

    @Test
    fun noClimberMeansWholeVideo() {
        val c = clip(Phase(5.0, 0.5, 0.5, visible = false))
        assertEquals(TrimWindow(0L, c.pts.last()), c.suggest())
    }

    @Test
    fun tooShortSpanFallsBackToWholeVideo() {
        // 등반자 1초 — 오검출 가능성이 커 자르지 않는다
        val c = clip(Phase(10.0, 0.5, 0.5, visible = false), Phase(1.0, 0.5, 0.5), Phase(10.0, 0.5, 0.5, visible = false))
        assertEquals(TrimWindow(0L, c.pts.last()), c.suggest())
    }

    @Test
    fun frameIndexMapAnchorsFirstRenderedFrameToTrimStart() {
        val p = pts(300)
        val map = FrameIndexMap(p, startUs = 2_000_000L) // 2.0s = 60번째 프레임
        // 렌더러가 클리핑 뒤 pts를 0부터 주든 원래 시간축으로 주든, 첫 프레임 = 60
        assertEquals(60, map.indexFor(0L))
        assertEquals(61, map.indexFor(33_333L))
        assertEquals(90, map.indexFor(1_000_000L))
        val map2 = FrameIndexMap(p, startUs = 2_000_000L)
        assertEquals(60, map2.indexFor(2_000_000L))
        assertEquals(90, map2.indexFor(3_000_000L))
        assertEquals(299, map2.indexFor(99_000_000L)) // 끝을 넘으면 마지막 프레임
    }

    @Test
    fun frameIndexMapRoundsToNearestFrame() {
        val map = FrameIndexMap(pts(300), startUs = 0L)
        assertEquals(0, map.indexFor(0L))
        assertEquals(1, map.indexFor(20_000L)) // 33.3ms 프레임 간격의 중간을 넘음
        assertEquals(0, map.indexFor(15_000L))
    }
}

class NearestFrameTest {
    @Test
    fun nearestByAbsolutePts() {
        val p = LongArray(300) { (it * 1_000_000L / 30.0).toLong() }
        assertEquals(0, FrameIndexMap.nearest(p, -5_000L))
        assertEquals(150, FrameIndexMap.nearest(p, 5_000_000L))
        assertEquals(150, FrameIndexMap.nearest(p, 5_010_000L))
        assertEquals(151, FrameIndexMap.nearest(p, 5_020_000L))
        assertEquals(299, FrameIndexMap.nearest(p, 99_000_000L))
    }
}
