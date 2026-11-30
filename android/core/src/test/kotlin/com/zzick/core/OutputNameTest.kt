package com.zzick.core

import com.zzick.core.overlay.CaptureDate
import com.zzick.core.overlay.Grade
import com.zzick.core.overlay.OverlayInfo
import com.zzick.core.store.OutputName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** 결과 영상 파일명: solzzick_<원본 촬영 일시>.mp4 — 원본과 짝을 찾고 촬영일 순으로 정렬되게(사용자 요청). */
class OutputNameTest {
    private val now = LocalDateTime.of(2026, 10, 16, 9, 1, 2)
    private val taken = LocalDateTime.of(2026, 5, 25, 9, 30, 59)

    @Test fun galaxyFileNameTimeComesFirst() =
        assertEquals("solzzick_20260525_093059.mp4", OutputName.forSource(LocalDateTime.of(2026, 10, 1, 0, 0), "20260525_093059.mp4", now))

    @Test fun editedGalleryCopyKeepsTheOriginalTime() =
        assertEquals("solzzick_20261011_110708.mp4", OutputName.forSource(null, "20261011_110708~2.mp4", now))

    @Test fun captureTimeWhenFileNameHasNone() =
        assertEquals("solzzick_20260525_093059.mp4", OutputName.forSource(taken, "KakaoTalk_Video_abc.mp4", now))

    @Test fun nowWhenNothingIsKnown() =
        assertEquals("solzzick_20261016_090102.mp4", OutputName.forSource(null, null, now))

    @Test fun captureTimeIsReadInLocalTime() =
        assertEquals(taken, CaptureDate.parseDateTime("20260525T003059.000Z", ZoneId.of("Asia/Seoul")))

    /** 리뷰에서 찾음: 더 긴 숫자열의 일부를 일시로 잡지 않는다. */
    @Test fun digitsInsideLongerNumbersAreNotATime() =
        assertEquals("solzzick_20260525_093059.mp4", OutputName.forSource(taken, "IMG_123456789_1234567.mp4", now))

    /** 사용자 요청: 난이도를 고르면 파일명에 영문 색 이름을 붙인다(pink, purple, yellow …). */
    @Test fun gradeColorIsAppended() =
        assertEquals("solzzick_20260525_093059_purple.mp4", OutputName.forSource(null, "20260525_093059.mp4", now, OverlayInfo(grade = Grade.PURPLE).gradeTag))

    @Test fun everyGradeHasAPlainLowercaseName() =
        Grade.entries.forEach { g -> assertTrue("$g", OutputName.forSource(null, null, now, OverlayInfo(grade = g).gradeTag).matches(Regex("""solzzick_\d{8}_\d{6}_[a-z]+\.mp4"""))) }

    /** 사용자 요청: 문구로 된 난이도는 그 문구 그대로 파일명에. */
    @Test fun textGradeIsAppendedAsTyped() =
        assertEquals("solzzick_20260525_093059_U-15-9.mp4", OutputName.forSource(null, "20260525_093059.mp4", now, OverlayInfo(gradeText = " U-15-9 ").gradeTag))

    /** 파일명에 쓸 수 없는 글자와 공백만 '-'로. */
    @Test fun unsafeCharactersInTextGradeAreReplaced() =
        assertEquals("solzzick_20260525_093059_V4-5-상.mp4", OutputName.forSource(null, "20260525_093059.mp4", now, "V4/5 :상"))

    @Test fun textGradeOfOnlyUnsafeCharactersAddsNothing() =
        assertEquals("solzzick_20260525_093059.mp4", OutputName.forSource(null, "20260525_093059.mp4", now, " / "))

    /** 리뷰에서 찾음: 전각·줄바꿈 없는 공백과 제어 문자도 '-'로, 연달아 나오면 하나로. */
    @Test fun otherSpacesAreReplacedAndDashesCollapse() {
        assertEquals("solzzick_20260525_093059_U-15.mp4", OutputName.forSource(null, "20260525_093059.mp4", now, "U\u300015"))
        assertEquals("solzzick_20260525_093059_A-B.mp4", OutputName.forSource(null, "20260525_093059.mp4", now, "A - B\u00A0"))
        assertEquals("solzzick_20260525_093059_A-B.mp4", OutputName.forSource(null, "20260525_093059.mp4", now, "A\u0007B"))
    }

    /** 리뷰에서 찾음: 영상에 새기는 길이와 같게 잘라 붙인다. */
    @Test fun textGradeInFileNameIsCappedLikeTheOverlay() =
        assertEquals("A".repeat(OverlayInfo.MAX_GRADE), OverlayInfo(gradeText = "A".repeat(30)).gradeTag)
}
