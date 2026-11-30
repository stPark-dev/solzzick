package com.zzick.core.store

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 결과 영상 파일명: solzzick_<원본 촬영 일시>[_<난이도>].mp4 — 원본(갤럭시 YYYYMMDD_HHMMSS.mp4)과 짝을 찾고 촬영일 순으로 정렬되게.
 * 일시는 원본 파일명 속 일시(갤러리에서 잘라 저장한 ~2 사본도 원래 일시) → 영상의 촬영 일시 → 만든 시각 순.
 * 난이도: 색은 영문 색 이름(purple 등 — 한글은 외부로 옮길 때 깨질 수 있어서), 문구 난이도는 입력한 그대로(사용자 요청,
 * 파일명에 못 쓰는 글자와 공백만 '-'로). 같은 이름이 있으면 안드로이드가 " (1)"을 붙인다.
 */
object OutputName {
    private val IN_NAME = Regex("""(?<!\d)(\d{8}_\d{6})(?!\d)""") // 더 긴 숫자열의 일부는 아니게
    private val FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

    private val UNSAFE = Regex("""[\\/:*?"<>|\s\p{Z}\p{Cntrl}-]+""") // 공백(전각 등)·제어 문자 포함, '-'가 이어지면 하나로

    /** @param grade 붙일 난이도(OverlayInfo.gradeTag) */
    fun forSource(captureTime: LocalDateTime?, sourceName: String?, now: LocalDateTime, grade: String? = null): String {
        val stamp = sourceName?.let { IN_NAME.find(it)?.value } ?: (captureTime ?: now).format(FORMAT)
        val tag = grade?.replace(UNSAFE, "-")?.trim('-')?.ifEmpty { null }?.let { "_$it" } ?: ""
        return "solzzick_$stamp$tag.mp4"
    }
}
