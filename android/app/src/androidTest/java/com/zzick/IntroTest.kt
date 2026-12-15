package com.zzick

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zzick.core.overlay.Grade
import com.zzick.core.overlay.Intro
import com.zzick.core.overlay.IntroFont
import com.zzick.core.overlay.IntroShape
import com.zzick.core.overlay.OverlayInfo
import com.zzick.core.trim.TrimWindow
import com.zzick.core.vcam.EditSettings
import com.zzick.decode.FrameDecoder
import com.zzick.pipeline.ClimbPipeline
import com.zzick.pipeline.IntroImage
import com.zzick.pipeline.OverlayPrefs
import com.zzick.ui.IntroControls
import com.zzick.ui.IntroLayer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** 사용자 요청: 오늘 푼 난이도와 개수를 처음 3초 보여주는 인트로 — 그림, 결과 영상, 설정 화면, 끌기·벌리기. */
@RunWith(AndroidJUnit4::class)
class IntroTest {
    @get:Rule val compose = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val on = Intro(enabled = true).withCount(Grade.BLACK, 5).withCount(Grade.RED, 6)

    private fun opaqueBox(b: Bitmap): IntArray {
        var x0 = b.width; var y0 = b.height; var x1 = -1; var y1 = -1
        for (y in 0 until b.height step 2) for (x in 0 until b.width step 2) {
            if (Color.alpha(b.getPixel(x, y)) > 128) { x0 = minOf(x0, x); y0 = minOf(y0, y); x1 = maxOf(x1, x); y1 = maxOf(y1, y) }
        }
        return intArrayOf(x0, y0, x1, y1)
    }

    @Test
    fun nothingIsDrawnUnlessTheIntroIsOnWithCounts() {
        assertNull(IntroImage.frame(ctx, Intro(), 1080, 1920))
        assertNull(IntroImage.frame(ctx, on.copy(enabled = false), 1080, 1920))
        assertNull(IntroImage.frame(ctx, Intro(enabled = true), 1080, 1920))
    }

    @Test
    fun blockIsDrawnAroundItsPosition() {
        val top = opaqueBox(IntroImage.frame(ctx, on, 1080, 1920)!!)
        assertEquals("가운데에", 540.0, (top[0] + top[2]) / 2.0, 30.0)
        assertEquals("위쪽 1/4에", 480.0, (top[1] + top[3]) / 2.0, 30.0)
        val low = opaqueBox(IntroImage.frame(ctx, on.copy(x = 0.3, y = 0.75), 1080, 1920)!!)
        assertEquals(1440.0, (low[1] + low[3]) / 2.0, 30.0)
        assertTrue("옮긴 쪽으로", (low[0] + low[2]) / 2.0 < 480)
    }

    @Test
    fun sizeShapeAndFontChangeTheDrawing() {
        val base = IntroImage.frame(ctx, on, 1080, 1920)!!
        val w1 = opaqueBox(base).let { it[2] - it[0] }
        val w2 = opaqueBox(IntroImage.frame(ctx, on.copy(scale = 1.5), 1080, 1920)!!).let { it[2] - it[0] }
        assertEquals("1.5배", 1.5, w2.toDouble() / w1, 0.1)
        assertFalse("하트는 동그라미와 다르게", base.sameAs(IntroImage.frame(ctx, on.copy(shape = IntroShape.HEART), 1080, 1920)))
        val fonts = IntroFont.entries.map { IntroImage.frame(ctx, on.copy(font = it), 1080, 1920)!! }
        for (i in fonts.indices) for (j in i + 1 until fonts.size) assertFalse("${IntroFont.entries[i]}와 ${IntroFont.entries[j]}가 같음", fonts[i].sameAs(fonts[j]))
    }

    /** 곱하기 기호가 고른 글꼴에 있어야 숫자와 같은 모양으로 그려진다(리뷰: 주아·개구에는 ×가 없음). */
    @Test
    fun everyFontHasItsOwnTimesSign() {
        for (f in IntroFont.entries) {
            val paint = android.graphics.Paint().apply { typeface = IntroImage.typeface(ctx, f) }
            assertTrue("$f 글꼴에 '${IntroImage.times(f)}'가 없음", paint.hasGlyph(IntroImage.times(f)))
        }
    }

    /** 결과 영상: 인트로는 처음 3초에만 있고 그 뒤에는 없다. */
    @Test
    fun renderedVideoShowsIntroOnlyForTheFirstThreeSeconds() {
        val pipeline = ClimbPipeline(ctx)
        val src = Uri.fromFile(File(ctx.filesDir, "videos/20260927_113733.mp4"))
        val outDir = File(ctx.getExternalFilesDir(null), "e2e").apply { mkdirs() }
        val analysis = pipeline.analyze(src, tap = null) {}
        val window = TrimWindow(analysis.firstPtsUs + 3_000_000, analysis.firstPtsUs + 8_000_000)
        fun frames(o: OverlayInfo, name: String): Map<Int, Bitmap> {
            val out = File(outDir, name).apply { delete() }
            runBlocking { pipeline.render(src, analysis, EditSettings(overlay = o).toParams(), out, window, overlay = o) {} }
            val got = HashMap<Int, Bitmap>()
            FrameDecoder(out.path, targetHeight = 1920).decode(maxFrames = 125) { i, _, bmp -> if (i == 15 || i == 120) got[i] = bmp.copy(bmp.config!!, false) }
            return got
        }
        val plain = frames(OverlayInfo(), "intro_none.mp4")
        val withIntro = frames(OverlayInfo(intro = on), "intro_on.mp4")
        File(outDir, "intro_on.jpg").outputStream().use { withIntro[15]!!.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        fun diff(i: Int): Double {
            val a = plain[i]!!; val b = withIntro[i]!!
            val (x0, y0, x1, y1) = listOf((a.width * 0.25).toInt(), (a.height * 0.2).toInt(), (a.width * 0.75).toInt(), (a.height * 0.3).toInt())
            var sum = 0.0; var n = 0
            for (y in y0 until y1 step 4) for (x in x0 until x1 step 4) {
                val p = a.getPixel(x, y); val q = b.getPixel(x, y)
                sum += abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q)); n++
            }
            return sum / n / 3
        }
        assertTrue("0.5초에 인트로가 없음: ${diff(15)}", diff(15) > 8)
        assertTrue("4초에도 인트로가 남음: ${diff(120)}", diff(120) < 3)
    }

    /** 다음 영상에도 개수·모양·글꼴·위치·크기는 그대로, 넣을지는 영상마다 새로 고른다. */
    @Test
    fun remembersIntroContentsButNotWhetherItIsOn() {
        val intro = on.copy(shape = IntroShape.HEART, font = IntroFont.HAND, x = 0.3, y = 0.6, scale = 1.4)
        OverlayPrefs(ctx).save(OverlayInfo(intro = intro))
        assertEquals(intro.copy(enabled = false), OverlayPrefs(ctx).load().intro)
        OverlayPrefs(ctx).save(OverlayInfo())
        assertEquals(Intro(), OverlayPrefs(ctx).load().intro)
    }

    @Test
    fun controlsTurnOnCountShapeAndFont() {
        var intro by mutableStateOf(Intro())
        compose.setContent { IntroControls(intro) { intro = it } }
        compose.onNodeWithText("색을 눌러 난이도 추가").assertExists()
        compose.onNodeWithTag("introEnabled").assertIsOff().performClick()
        compose.onNodeWithTag("introEnabled").assertIsOn()
        assertTrue(intro.enabled)
        assertEquals("켜면 바로 보이게 검정 1개", 1, intro.countOf(Grade.BLACK))
        compose.onNodeWithTag("introPlus_BLACK").performClick()
        compose.onNodeWithTag("introPlus_BLACK").performClick()
        assertEquals(3, intro.countOf(Grade.BLACK))
        compose.onNodeWithTag("introMinus_BLACK").performClick()
        assertEquals(2, intro.countOf(Grade.BLACK))
        compose.onNodeWithTag("introAdd_RED").performClick()
        assertEquals(listOf(Grade.BLACK, Grade.RED), intro.counts.map { it.grade })
        compose.onNodeWithTag("introMinus_RED").performClick()
        assertEquals("0이 되면 빠진다", listOf(Grade.BLACK), intro.counts.map { it.grade })
        compose.onNodeWithTag("introShape_HEART").performClick()
        assertEquals(IntroShape.HEART, intro.shape)
        compose.onNodeWithTag("introFont_DISPLAY").performClick()
        assertEquals(IntroFont.DISPLAY, intro.font)
    }

    /** 사용자 피드백(줄이 안 맞음): 개수는 −와 + 사이 가운데, 줄의 색 도형은 아래 추가용 도형과 같은 세로줄. */
    @Test
    fun countRowsAreAligned() {
        val intro = Intro(enabled = true).withCount(Grade.BLACK, 5).withCount(Grade.RED, 99)
        compose.setContent { IntroControls(intro) {} }
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        for (g in listOf(Grade.BLACK, Grade.RED)) {
            val minus = bounds("introMinus_${g.name}")
            val plus = bounds("introPlus_${g.name}")
            val count = bounds("introCount_${g.name}")
            assertEquals("$g 개수가 가운데", (minus.right + plus.left) / 2, count.center.x, 2f)
        }
        assertTrue("한 자리 숫자는 두 자리보다 좁게(칸이 아니라 글자 크기)", bounds("introCount_BLACK").width < bounds("introCount_RED").width)
        assertEquals("줄의 색 도형과 추가용 도형이 같은 세로줄", bounds("introAdd_ORANGE").center.x, bounds("introIcon_BLACK").center.x, 2f)
    }

    /** 사용자 피드백: 3초가 지나면 미리보기에서도 사라진다(결과와 같게). 누르고 있는 동안만 보여 옮길 수 있다. */
    @Test
    fun afterThreeSecondsIntroIsHiddenUntilTouched() {
        var intro by mutableStateOf(on)
        compose.setContent {
            Box(Modifier.size(270.dp, 480.dp).testTag("preview")) { IntroLayer(intro, outW = 1080, outH = 1920, hidden = true) { intro = it } }
        }
        Thread.sleep(500) // 그림은 다른 스레드에서 그려진다 — 준비된 뒤에도 숨어 있어야 한다
        compose.waitForIdle()
        compose.onNodeWithContentDescription("인트로").assertDoesNotExist()
        compose.onNodeWithTag("preview").performTouchInput { down(center) }
        compose.waitUntil(2_000) { compose.onAllNodesWithContentDescription("인트로").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("preview").performTouchInput { moveBy(Offset(width * 0.2f, 0f)); up() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("인트로").assertDoesNotExist()
        assertEquals("숨어 있어도 옮겨진다", 0.7, intro.x, 0.06)
    }

    /** 사용자 요청: 미리보기에서 인트로를 끌어 옮기고 두 손가락으로 크기를 바꾼다. */
    @Test
    fun introIsMovedByDraggingAndResizedByPinching() {
        var intro by mutableStateOf(on)
        compose.setContent {
            Box(Modifier.size(270.dp, 480.dp).testTag("preview")) { IntroLayer(intro, outW = 1080, outH = 1920, hidden = false) { intro = it } }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("preview").performTouchInput { swipe(center, center + Offset(width * 0.2f, height * 0.25f), 400) }
        compose.waitForIdle()
        assertEquals("오른쪽으로", 0.7, intro.x, 0.06)
        assertEquals("아래로", 0.5, intro.y, 0.06)
        val before = intro.scale
        compose.onNodeWithTag("preview").performTouchInput {
            pinch(center - Offset(40f, 0f), center - Offset(120f, 0f), center + Offset(40f, 0f), center + Offset(120f, 0f), 400)
        }
        compose.waitForIdle()
        assertTrue("벌리면 커진다: $before → ${intro.scale}", intro.scale > before * 1.8)
    }
}
