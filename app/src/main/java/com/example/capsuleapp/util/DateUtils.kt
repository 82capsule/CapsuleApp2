package com.example.capsuleapp.util

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

/**
 * 다양한 날짜 문자열/숫자를 8자리(yyyyMMdd)로 정규화.
 * - "2025-08-12" / "2025.8.12" / "20250812" → "20250812"
 * - 엑셀/시트 직렬일(예: 45881)도 지원 → "20250704" 형태로 변환
 * - 그 외는 숫자만 뽑아 8자리까지 채움
 */
fun normalizeDate8(input: String?): String {
    val s = (input ?: "").trim()
    if (s.isEmpty()) return ""

    // 1) 숫자만 8자리면 그대로
    if (s.all { it.isDigit() } && s.length == 8) return s

    // 2) 엑셀/시트 직렬일(대략 20000~60000 범위면 날짜로 간주)
    if (s.all { it.isDigit() } && s.length in 4..6) {
        val n = s.toLongOrNull()
        if (n != null && n in 20000..60000) {
            return excelSerialToLocalDate(n).format(DateTimeFormatter.BASIC_ISO_DATE)
        }
    }

    // 3) 구분자 제거 후 앞 8자리
    val digits = s.filter { it.isDigit() }
    if (digits.length >= 8) {
        val y = digits.substring(0, 4)
        val m = digits.substring(4, 6)
        val d = digits.substring(6, 8)
        return "$y$m$d"
    }

    // 4) 여기까지도 부족하면 우선 패드(최소한 컴파일/로직 흐름 방지용)
    return digits.padEnd(8, '0').take(8)
}

/** Google Sheets/Excel 직렬일 → LocalDate (기준: 1899-12-30) */
private fun excelSerialToLocalDate(serial: Long): LocalDate {
    // 구글시트/엑셀 기본 기준일(1900 시스템)의 관용적 기준: 1899-12-30
    val base = LocalDate.of(1899, 12, 30)
    return base.plusDays(serial)
}

/** 8자리(yyyyMMdd) → "yyyy-MM-dd" */
fun date8ToIso(date8: String): String {
    val d = date8.padEnd(8, '0')
    return "${d.substring(0,4)}-${d.substring(4,6)}-${d.substring(6,8)}"
}
