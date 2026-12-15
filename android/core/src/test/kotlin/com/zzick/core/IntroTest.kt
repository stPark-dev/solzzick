package com.zzick.core

import com.zzick.core.batch.BatchQueue
import com.zzick.core.overlay.Grade
import com.zzick.core.overlay.Intro
import com.zzick.core.overlay.IntroClock
import com.zzick.core.overlay.IntroCount
import com.zzick.core.overlay.IntroFont
import com.zzick.core.overlay.IntroShape
import com.zzick.core.overlay.OverlayInfo
import com.zzick.core.store.BatchQueueCodec
import com.zzick.core.vcam.EditSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/** 사용자 요청: 오늘 어떤 난이도를 몇 개 풀었는지 처음 3초 보여주는 인트로. 영상마다 넣거나 뺄 수 있다. */
class IntroTest {
    @Test
    fun introIsOffUntilTheUserTurnsItOn() {
        assertFalse(OverlayInfo().intro.enabled)
        assertFalse(OverlayInfo().intro.shown)
    }

    @Test
    fun introIsShownOnlyWhenOnAndSomethingIsCounted() {
        val counted = Intro().withCount(Grade.BLACK, 5)
        assertFalse("켜지 않으면 넣지 않는다", counted.shown)
        assertFalse("센 게 없으면 넣지 않는다", Intro(enabled = true).shown)
        assertTrue(counted.copy(enabled = true).shown)
    }

    /** 사용자 피드백: 켜기만 하고 난이도가 없으면 아무것도 안 보여 헷갈린다 — 켜면 검정 1개로 바로 보이게. */
    @Test
    fun turningOnWithNothingCountedStartsWithOneGrade() {
        val on = Intro().turnedOn(true)
        assertTrue(on.shown)
        assertEquals(listOf(IntroCount(Grade.BLACK, 1)), on.counts)
        val kept = Intro().withCount(Grade.RED, 6).turnedOn(true)
        assertEquals("센 게 있으면 그대로", listOf(IntroCount(Grade.RED, 6)), kept.counts)
        assertFalse(kept.turnedOn(false).enabled)
        assertEquals("끄면 개수는 남긴다", kept.counts, kept.turnedOn(false).counts)
    }

    @Test
    fun countsKeepTheOrderTheyWereAddedIn() {
        val i = Intro().withCount(Grade.BLACK, 5).withCount(Grade.RED, 6).withCount(Grade.BLACK, 7)
        assertEquals(listOf(IntroCount(Grade.BLACK, 7), IntroCount(Grade.RED, 6)), i.counts)
        assertEquals(6, i.countOf(Grade.RED))
        assertEquals(0, i.countOf(Grade.BLUE))
    }

    @Test
    fun countOfZeroRemovesTheGradeAndCountsAreCapped() {
        val i = Intro().withCount(Grade.BLACK, 5).withCount(Grade.RED, 6)
        assertEquals(listOf(IntroCount(Grade.RED, 6)), i.withCount(Grade.BLACK, 0).counts)
        assertEquals(Intro.MAX_COUNT, i.withCount(Grade.RED, 1000).countOf(Grade.RED))
        assertEquals(listOf(IntroCount(Grade.BLACK, 5)), i.withCount(Grade.RED, -3).counts)
    }

    @Test
    fun sizeAndPositionStayInRange() {
        val i = Intro()
        assertEquals(Intro.MAX_SCALE, i.scaledBy(100.0).scale, 1e-9)
        assertEquals(Intro.MIN_SCALE, i.scaledBy(0.01).scale, 1e-9)
        val moved = i.movedBy(5.0, -5.0)
        assertEquals(1.0, moved.x, 1e-9)
        assertEquals(0.0, moved.y, 1e-9)
    }

    @Test
    fun blockIsCentredOnItsPositionAndKeptInsideTheFrame() {
        val centre = Intro(x = 0.5, y = 0.25).place(1080.0, 1920.0, 400.0, 100.0)
        assertEquals(340.0, centre.first, 1e-9)
        assertEquals(430.0, centre.second, 1e-9)
        val corner = Intro(x = 1.0, y = 0.0).place(1080.0, 1920.0, 400.0, 100.0)
        assertEquals("오른쪽 밖으로 나가지 않게", 680.0, corner.first, 1e-9)
        assertEquals("위로 나가지 않게", 0.0, corner.second, 1e-9)
        val huge = Intro().place(1080.0, 1920.0, 2000.0, 100.0)
        assertEquals("화면보다 넓으면 왼쪽에 붙인다", 0.0, huge.first, 1e-9)
    }

    /** 끝까지 끈 뒤에도 그려진 자리가 저장돼, 반대로 끌면 바로 움직인다(리뷰: 가장자리에서 걸림). */
    @Test
    fun positionIsSettledToWhereTheBlockIsDrawn() {
        val pushed = Intro(x = 1.0, y = 0.0).settled(1080.0, 1920.0, 600.0, 100.0)
        assertEquals(780.0 / 1080, pushed.x, 1e-9)
        assertEquals(50.0 / 1920, pushed.y, 1e-9)
        assertEquals(0.5, Intro(x = 0.5, y = 0.5).settled(1080.0, 1920.0, 600.0, 100.0).x, 1e-9)
    }

    /** 렌더러가 pts를 0부터 주든 원래 시간축으로 주든, 첫 프레임부터 3초만 보인다. */
    @Test
    fun introIsVisibleForTheFirstThreeSecondsOfTheClip() {
        for (first in listOf(0L, 12_345_678L)) {
            val clock = IntroClock()
            assertEquals(1f, clock.alphaAt(first))
            assertEquals(1f, clock.alphaAt(first + 2_966_000))
            assertEquals(0f, clock.alphaAt(first + Intro.DURATION_US))
            assertEquals(0f, clock.alphaAt(first + 10_000_000))
        }
    }

    @Test
    fun introSurvivesBatchListSaveAndRestore() {
        val intro = Intro(
            enabled = true, shape = IntroShape.HEART, font = IntroFont.DISPLAY, x = 0.3, y = 0.7, scale = 1.6,
        ).withCount(Grade.BLACK, 5).withCount(Grade.RED, 6)
        val o = OverlayInfo(gym = "더클라임", intro = intro)
        val q = BatchQueue<String>().add(listOf("content://a")).let { it.withCommon(it.jobs[0].id, EditSettings(overlay = o)) }
        val bytes = ByteArrayOutputStream().also { BatchQueueCodec.write(q, it) }.toByteArray()
        assertEquals(o, BatchQueueCodec.read<String>(ByteArrayInputStream(bytes))!!.jobs[0].common.overlay)
    }

    /** 0.4.12가 저장한 목록(버전 5, 인트로 없음)도 읽힌다. */
    @Test
    fun listSavedBeforeIntroStillLoads() {
        val bytes = ByteArrayOutputStream().also { o ->
            DataOutputStream(o).apply {
                writeInt(0x534A5A42); writeInt(5); writeInt(2); writeInt(2) // 매직, 버전 5, nextId, nextJobId
                writeInt(1) // 작업 1개
                writeInt(1); writeLong(0L); writeBoolean(false) // id, 만든 시각, 이름 없음
                writeDouble(1.3); writeDouble(1.0); writeUTF("R9x16"); writeBoolean(true) // 카메라 설정
                writeUTF("더클라임"); writeBoolean(false); writeBoolean(false); writeUTF("BOTTOM_LEFT"); writeUTF("U-15-9") // 표시
                writeInt(1) // 영상 1개
                writeInt(1); writeUTF("content://a"); writeUTF("QUEUED"); writeFloat(0f)
                repeat(5) { writeBoolean(false) }
                writeInt(1) // jobId
                flush()
            }
        }.toByteArray()
        val overlay = BatchQueueCodec.read<String>(ByteArrayInputStream(bytes))!!.jobs[0].common.overlay
        assertEquals(OverlayInfo(gym = "더클라임", gradeText = "U-15-9"), overlay)
        assertEquals(Intro(), overlay.intro)
    }
}
