package com.zzick.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzick.R
import com.zzick.core.overlay.Grade
import com.zzick.core.overlay.Intro
import com.zzick.core.overlay.IntroFont
import com.zzick.core.overlay.IntroShape
import com.zzick.pipeline.IntroImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** "인트로" 한 줄 — 요약을 보여주고, 누르면 시트에서 고른다(영상에 표시와 같은 방식). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntroSection(intro: Intro, onChange: (Intro) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val summary = if (!intro.shown) "없음" else intro.counts.joinToString(" · ") { "${it.grade.label} ${it.count}" }
    Row(Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("인트로", Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Text(summary, style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft)
        Text("  ›", color = Brand.InkSoft)
    }
    if (open) {
        ModalBottomSheet(onDismissRequest = { open = false }, containerColor = Brand.Cream) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("처음 3초 인트로", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "오늘 푼 난이도와 개수를 영상 처음 3초에 보여줘요. 영상마다 넣을지 고를 수 있어요. " +
                        "미리보기에서 한 손가락으로 끌어 옮기고, 두 손가락으로 벌리거나 오므려 크기를 바꿔요.",
                    style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft,
                )
                IntroControls(intro, onChange)
            }
        }
    }
}

/** 넣을지, 난이도별 개수(−/+), 모양, 숫자 글꼴, 크기. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntroControls(intro: Intro, onChange: (Intro) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(intro.enabled, role = Role.Switch) { onChange(intro.turnedOn(it)) }.testTag("introEnabled"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("이 영상에 넣기", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Switch(checked = intro.enabled, onCheckedChange = null)
        }
        if (intro.enabled && intro.counts.isEmpty()) {
            Text("난이도를 하나 이상 추가해야 들어가요.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Brand.Orange)
        }
        for (c in intro.counts) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // 아래 추가용 도형(38dp 칸)과 같은 세로줄에
                Box(Modifier.size(38.dp).testTag("introIcon_${c.grade.name}"), contentAlignment = Alignment.Center) { GradeIcon(c.grade, intro.shape, 28.dp) }
                Text(c.grade.label, Modifier.weight(1f))
                StepButton("−", "${c.grade.label} 하나 빼기", "introMinus_${c.grade.name}") { onChange(intro.withCount(c.grade, c.count - 1)) }
                // 한 자리든 두 자리든 −와 + 사이 가운데
                Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) {
                    Text("${c.count}", Modifier.testTag("introCount_${c.grade.name}"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                StepButton("+", "${c.grade.label} 하나 더", "introPlus_${c.grade.name}") { onChange(intro.withCount(c.grade, c.count + 1)) }
            }
        }
        Text("색을 눌러 난이도 추가", style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (g in Grade.entries.filter { intro.countOf(it) == 0 }) {
                Box(
                    Modifier.size(38.dp).background(Color.White.copy(alpha = 0.7f), CircleShape)
                        .clickable { onChange(intro.withCount(g, 1)) }
                        .semantics { contentDescription = "${g.label} 추가" }
                        .testTag("introAdd_${g.name}"),
                    contentAlignment = Alignment.Center,
                ) { GradeIcon(g, intro.shape, 24.dp) }
            }
        }
        ChoiceRow("모양", IntroShape.entries, intro.shape, { "introShape_${it.name}" }, { onChange(intro.copy(shape = it)) }) { Text(it.label, fontSize = 13.sp, color = if (it == intro.shape) Color.White else Brand.Ink) }
        ChoiceRow("숫자 글꼴", IntroFont.entries, intro.font, { "introFont_${it.name}" }, { onChange(intro.copy(font = it)) }) {
            Text("${IntroImage.times(it)}5", fontFamily = it.family, fontSize = 20.sp, color = if (it == intro.font) Color.White else Brand.Ink)
        }
        LabeledSlider("크기", "%.1f배".format(intro.scale), intro.scale.toFloat(), Intro.MIN_SCALE.toFloat()..Intro.MAX_SCALE.toFloat()) {
            onChange(intro.copy(scale = it.toDouble()))
        }
    }
}

private val IntroFont.family: FontFamily
    get() = FontFamily(Font(when (this) {
        IntroFont.ROUND -> R.font.intro_round
        IntroFont.HAND -> R.font.intro_hand
        IntroFont.DISPLAY -> R.font.intro_display
    }))

@Composable
private fun StepButton(label: String, description: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).background(Color.White.copy(alpha = 0.8f), CircleShape).border(1.dp, Brand.InkSoft.copy(alpha = 0.3f), CircleShape)
            .clickable(onClick = onClick).semantics { contentDescription = description }.testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Brand.Ink) }
}

@Composable
private fun <T> ChoiceRow(title: String, options: List<T>, selected: T, tag: (T) -> String, onPick: (T) -> Unit, label: @Composable (T) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (o in options) {
                val on = o == selected
                Box(
                    Modifier.width(72.dp).height(36.dp)
                        .background(if (on) Brand.HoldBlue else Color.White.copy(alpha = 0.7f), RoundedCornerShape(50))
                        .border(1.dp, if (on) Brand.HoldBlue else Brand.InkSoft.copy(alpha = 0.3f), RoundedCornerShape(50))
                        .selectable(on, role = Role.RadioButton) { onPick(o) }.testTag(tag(o)),
                    contentAlignment = Alignment.Center,
                ) { label(o) }
            }
        }
    }
}

/** 결과 영상과 같은 모양의 난이도 도형. */
@Composable
fun GradeIcon(grade: Grade, shape: IntroShape, size: Dp) {
    Canvas(Modifier.size(size)) {
        drawIntoCanvas { IntroImage.drawIcon(it.nativeCanvas, shape, grade, 0f, 0f, this.size.minDimension) }
    }
}

/**
 * 미리보기 위의 인트로: 결과와 같은 그림을 같은 자리에. 한 손가락으로 끌면 옮기고, 두 손가락으로 벌리면 커진다(사용자 요청).
 * 움직이는 동안은 화면에서만 따라가고 손을 떼면 한 번에 반영한다(설정 저장이 매 프레임 일어나지 않게).
 * @param hidden 처음 3초가 지난 뒤 — 결과처럼 사라지고, 누르고 있는 동안만 보여 옮길 수 있다(사용자 피드백).
 */
@Composable
fun IntroLayer(intro: Intro, outW: Int, outH: Int, hidden: Boolean, modifier: Modifier = Modifier.fillMaxSize(), onChange: (Intro) -> Unit) {
    if (!intro.shown) return
    val context = LocalContext.current
    val current by rememberUpdatedState(intro)
    val commit by rememberUpdatedState(onChange)
    // 그린 그림과 그때의 크기(크기를 바꾼 직후 새 그림이 오기 전에도 크기가 튀지 않게)
    val drawn by produceState<Pair<Bitmap, Double>?>(null, intro.counts, intro.shape, intro.font, intro.scale, outW, outH) {
        val scale = intro.scale
        delay(100) // 크기 막대를 미는 동안 매번 다시 그리지 않게
        value = withContext(Dispatchers.Default) { IntroImage.block(context, intro, outW, outH) }?.let { it to scale }
    }
    var drag by remember { mutableStateOf(Offset.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var touching by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier.pointerInput(outW, outH) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                touching = true
                do {
                    val event = awaitPointerEvent()
                    val pan = event.calculatePan()
                    val z = event.calculateZoom()
                    if (pan != Offset.Zero || z != 1f) {
                        drag += pan
                        zoom *= z
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
                touching = false
                val shown = drawn
                if ((drag != Offset.Zero || zoom != 1f) && shown != null) {
                    val next = current.movedBy(drag.x / size.width.toDouble(), drag.y / size.height.toDouble()).scaledBy(zoom.toDouble())
                    val (bmp, drawnScale) = shown
                    // 저장하는 자리 = 그려진 자리(가장자리에서 걸리지 않게)
                    commit(next.settled(outW.toDouble(), outH.toDouble(), bmp.width * next.scale / drawnScale, bmp.height * next.scale / drawnScale))
                    drag = Offset.Zero
                    zoom = 1f
                }
            }
        }.testTag("introLayer"),
    ) {
        if (hidden && !touching) return@BoxWithConstraints
        val (bmp, drawnScale) = drawn ?: return@BoxWithConstraints
        val live = current.movedBy(drag.x / constraints.maxWidth.toDouble(), drag.y / constraints.maxHeight.toDouble()).scaledBy(zoom.toDouble())
        val k = constraints.maxWidth / outW.toDouble() // 미리보기 px / 출력 px
        val bw = bmp.width * live.scale / drawnScale
        val bh = bmp.height * live.scale / drawnScale
        val (left, top) = live.place(outW.toDouble(), outH.toDouble(), bw, bh)
        val density = LocalDensity.current
        Image(
            bmp.asImageBitmap(), contentDescription = "인트로",
            modifier = Modifier.offset { IntOffset((left * k).roundToInt(), (top * k).roundToInt()) }
                .size(with(density) { (bw * k).toFloat().toDp() }, with(density) { (bh * k).toFloat().toDp() }),
            contentScale = ContentScale.FillBounds,
        )
    }
}
