package com.example.capsuleapp.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.capsuleapp.data.SheetsRepository
import com.example.capsuleapp.model.Row15
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min

/**
 * 82calender 시트의 A~O(15열)를 읽어 주간 캘린더로 가공하는 ViewModel.
 */
class CalendarViewModel(
    private val repo: SheetsRepository = SheetsRepository()
) : ViewModel() {

    data class ReservationSpan(
        val checkIn: LocalDate,
        val checkOut: LocalDate, // 체크아웃 당일은 숙박하지 않으므로 [checkIn, checkOut) 구간으로 해석
        val guest: String,
        val raw: Row15
    )

    data class CalendarUiState(
        val isLoading: Boolean = false,
        val error: String? = null,
        val days: List<LocalDate> = emptyList(),
        val rooms: List<String> = emptyList(), // ex) "MEN Domitory 101"
        val spansByRoom: Map<String, List<ReservationSpan>> = emptyMap()
    )

    private val _uiState = MutableStateFlow(CalendarUiState())
    val ui: StateFlow<CalendarUiState> = _uiState

    private val fmtIso = DateTimeFormatter.ISO_LOCAL_DATE
    private val fmt8 = DateTimeFormatter.BASIC_ISO_DATE

    /** from: 시작일(없으면 오늘), days: 표시 일수(기본 7) */
    fun load(from: LocalDate? = null, days: Int = 7) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            runCatching {
                // ✅ 헤더 스킵 금지 (CALENDAR_RANGE = A2:O500)
                val rows = repo.fetchCalendarRows(skipHeader = false)

                val start = from ?: LocalDate.now(korea())
                val count = days.coerceIn(1, 31)
                val windowDays = (0 until count).map { start.plusDays(it.toLong()) }
                val fromDate = start
                val toDateExclusive = start.plusDays(count.toLong()) // [from, to)

                // 유효 날짜만 파싱
                val parsed = rows.mapNotNull { r ->
                    val ci = parseDate(r.G) ?: return@mapNotNull null
                    val co = parseDate(r.I) ?: return@mapNotNull null
                    // 윈도우와 겹치지 않으면 제외
                    val overlaps = ci.isBefore(toDateExclusive) && co.isAfter(fromDate)
                    if (!overlaps) return@mapNotNull null
                    ReservationSpan(
                        checkIn = ci,
                        checkOut = co,
                        guest = r.N.ifBlank { r.L },
                        raw = r
                    )
                }

                // 방 키: "타입 + 공백 + 방번호" (웹과 동일 가독성)
                val roomKey: (Row15) -> String = { "${it.E} ${it.D}" }
                val rooms = parsed
                    .map { roomKey(it.raw) }
                    .toSet()
                    .toList()
                    .sortedWith(compareBy({ it.substringBeforeLast(' ') }, { it.substringAfterLast(' ') }))

                val spansByRoom = parsed.groupBy { roomKey(it.raw) }

                _uiState.value = CalendarUiState(
                    isLoading = false,
                    error = null,
                    days = windowDays,
                    rooms = rooms,
                    spansByRoom = spansByRoom
                )
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.message ?: "알 수 없는 오류")
            }
        }
    }

    /** 바 시작 인덱스(0-based)와 길이(일수)를 계산. checkout은 미포함. */
    fun barPositionFor(span: ReservationSpan, days: List<LocalDate>): Pair<Int, Int> {
        if (days.isEmpty()) return 0 to 0
        val from = days.first()
        val toExclusive = days.last().plusDays(1)

        val start = if (span.checkIn.isBefore(from)) from else span.checkIn
        val endExclusive = if (span.checkOut.isAfter(toExclusive)) toExclusive else span.checkOut

        if (!start.isBefore(endExclusive)) return 0 to 0

        val startIdx = max(0, ChronoUnit.DAYS.between(from, start).toInt())
        val len = min(
            days.size - startIdx,
            ChronoUnit.DAYS.between(start, endExclusive).toInt().coerceAtLeast(0)
        )
        return startIdx to len
    }

    // --------- 내부 유틸 ---------

    private fun korea() = java.time.ZoneId.of("Asia/Seoul")

    /** "yyyy-MM-dd" 또는 "yyyyMMdd" 또는 Excel 직렬일 문자열을 LocalDate로 파싱 */
    private fun parseDate(s: String?): LocalDate? {
        if (s == null) return null
        val t = s.trim()
        if (t.isEmpty()) return null

        // 1) yyyy-MM-dd
        runCatching { return LocalDate.parse(t, fmtIso) }

        // 2) yyyyMMdd
        if (t.length == 8 && t.all { it.isDigit() }) {
            runCatching { return LocalDate.parse(t, fmt8) }
        }

        // 3) Excel serial (20000~60000 가정)
        if (t.all { it.isDigit() } && t.length in 4..6) {
            val n = t.toLongOrNull()
            if (n != null && n in 20000..60000) {
                return excelSerialToDate(n)
            }
        }

        // 4) 숫자만 추출 → 앞 8자리 시도
        val digits = t.filter { it.isDigit() }
        if (digits.length >= 8) {
            val y = digits.substring(0, 4)
            val m = digits.substring(4, 6)
            val d = digits.substring(6, 8)
            val iso = "$y-$m-$d"
            runCatching { return LocalDate.parse(iso, fmtIso) }
        }
        return null
    }

    /** Excel/Sheets 직렬일(기준 1899-12-30) → LocalDate */
    private fun excelSerialToDate(serial: Long): LocalDate {
        val base = LocalDate.of(1899, 12, 30)
        return base.plusDays(serial)
    }
}
