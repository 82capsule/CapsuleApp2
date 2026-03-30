package com.example.capsuleapp.data

import com.example.capsuleapp.App
import com.example.capsuleapp.model.Row15
import com.example.capsuleapp.model.SheetBundle
import com.example.capsuleapp.util.normalizeDate8

class SheetsRepository(
    private val api: SheetsApi = SheetsClient.api
) {
    private suspend fun token() = TokenProvider.getAccessToken(App.app)

    suspend fun load(): SheetBundle {
        val t = TokenProvider.bearer(token())
        val main = api.getValues(SheetsConfig.SPREADSHEET_ID, SheetsConfig.MAIN_RANGE, t).values ?: emptyList()
        val back = api.getValues(SheetsConfig.SPREADSHEET_ID, SheetsConfig.BACKUP_RANGE, t).values ?: emptyList()
        return SheetBundle(main = toRows(main), backup = toRows(back))
    }

    // ---------- ✅ 캘린더(82calender) 읽기 ----------
    /**
     * 82calender 시트에서 A~O(15열) 데이터를 그대로 읽어 Row15 리스트로 반환.
     * @param skipHeader 시트 첫 행이 헤더라면 true, 아니면 false
     */
    suspend fun fetchCalendarRows(skipHeader: Boolean = true): List<Row15> {
        val t = TokenProvider.bearer(token())
        val raw = api.getValues(
            SheetsConfig.SPREADSHEET_ID,
            SheetsConfig.CALENDAR_RANGE,
            t
        ).values ?: emptyList()

        val body = if (skipHeader && raw.isNotEmpty()) raw.drop(1) else raw
        return toRows(body)
    }

    // ---------- 🔧 단일/배치 업데이트 ----------
    suspend fun updateMainRoom(rowIndex: Int, newRoom: String) {
        val t = TokenProvider.bearer(token())
        val row = 2 + rowIndex
        val range = "${SheetsConfig.SHEET_NAME}!D$row"
        api.updateValues(
            SheetsConfig.SPREADSHEET_ID, range, t, "RAW",
            ValueRange(range = range, values = listOf(listOf(newRoom)))
        )
    }

    suspend fun updateBackupRoomByKey(bookingNumber: String, checkInDate: String, newRoom: String) {
        val t = TokenProvider.bearer(token())
        val back = api.getValues(SheetsConfig.SPREADSHEET_ID, SheetsConfig.BACKUP_RANGE, t).values ?: emptyList()
        val cin = normalizeDate8(checkInDate)

        val updates = mutableListOf<ValueRange>()
        back.forEachIndexed { i, r ->
            val C = r.getOrNull(2)?.trim().orEmpty()
            val G = normalizeDate8(r.getOrNull(6).orEmpty())
            if (C == bookingNumber && G == cin) {
                val row = 41 + i
                val range = "${SheetsConfig.SHEET_NAME}!D$row"
                updates += ValueRange(range, values = listOf(listOf(newRoom)))
            }
        }
        if (updates.isNotEmpty()) {
            api.batchUpdate(SheetsConfig.SPREADSHEET_ID, t, BatchUpdateRequest(data = updates))
        }
    }

    suspend fun updateMainDates(rowIndex: Int, cin: String, cout: String) {
        val t = TokenProvider.bearer(token())
        val row = 2 + rowIndex
        api.batchUpdate(
            SheetsConfig.SPREADSHEET_ID, t,
            BatchUpdateRequest(
                data = listOf(
                    ValueRange("${SheetsConfig.SHEET_NAME}!G$row", values = listOf(listOf(normalizeDate8(cin)))),
                    ValueRange("${SheetsConfig.SHEET_NAME}!I$row", values = listOf(listOf(normalizeDate8(cout))))
                )
            )
        )
    }

    suspend fun updateBackupDatesByKey(bookingNumber: String, cin: String, cout: String) {
        val t = TokenProvider.bearer(token())
        val back = api.getValues(SheetsConfig.SPREADSHEET_ID, SheetsConfig.BACKUP_RANGE, t).values ?: emptyList()
        val ncin = normalizeDate8(cin); val ncout = normalizeDate8(cout)

        val updates = mutableListOf<ValueRange>()
        back.forEachIndexed { i, r ->
            val C = r.getOrNull(2)?.trim().orEmpty()
            val G = normalizeDate8(r.getOrNull(6).orEmpty())
            if (C == bookingNumber && G == ncin) {
                val row = 41 + i
                updates += ValueRange("${SheetsConfig.SHEET_NAME}!G$row", values = listOf(listOf(ncin)))
                updates += ValueRange("${SheetsConfig.SHEET_NAME}!I$row", values = listOf(listOf(ncout)))
            }
        }
        if (updates.isNotEmpty()) {
            api.batchUpdate(SheetsConfig.SPREADSHEET_ID, t, BatchUpdateRequest(data = updates))
        }
    }

    // ---------- 🔥 원-클릭: 메인 시트 덮어쓰기(체크인 보존) ----------
    suspend fun uploadRowsPreservingCheckin(rows2D: List<List<String>>) {
        if (rows2D.isEmpty()) return
        val t = TokenProvider.bearer(token())

        // 1) 기존 메인에서 '체크인' 예약번호(C열) 보존
        val prev = api.getValues(SheetsConfig.SPREADSHEET_ID, SheetsConfig.MAIN_RANGE, t).values ?: emptyList()
        val checked = HashSet<String>() // C열
        prev.forEach { r ->
            val c = (r.getOrNull(2) ?: "").trim()
            val o = (r.getOrNull(14) ?: "").trim()
            if (c.isNotEmpty() && o == "체크인") checked += c
        }

        // 2) 입력 rows2D 패딩/정책
        val patched = rows2D.map { r0 ->
            val r = (r0 + List(15){""}).take(15).toMutableList()
            val c = (r[2] ?: "").trim()
            val o = (r[14] ?: "").trim()
            r[6] = normalizeDate8(r[6]) // G
            r[8] = normalizeDate8(r[8]) // I
            r[14] = when {
                checked.contains(c) -> "체크인"
                o.isEmpty()         -> "대기중"
                else                -> o
            }
            r.toList()
        }

        // 3) 메인 영역 초기화(A2:O40) 후 덮어쓰기
        val empties = List(39) { List(15) { "" } }
        api.batchUpdate(
            SheetsConfig.SPREADSHEET_ID, t,
            BatchUpdateRequest(data = listOf(
                ValueRange(SheetsConfig.MAIN_RANGE, values = empties)
            ))
        )

        val range = "${SheetsConfig.SHEET_NAME}!A2:O${1 + patched.size}"
        api.updateValues(
            SheetsConfig.SPREADSHEET_ID, range, t, "RAW",
            ValueRange(range = range, values = patched)
        )
    }

    // ---------- ✅ 수기 등록: 메인/백업 각각 “한 줄 추가” ----------
    /** 메인(A2부터 쌓이는 영역)에 한 줄 추가 */
    suspend fun appendManualToMain(row: List<String>) {
        val t = TokenProvider.bearer(token())
        val current = api.getValues(SheetsConfig.SPREADSHEET_ID, SheetsConfig.MAIN_RANGE, t).values ?: emptyList()
        val nextRow = 2 + current.size // A2부터 쌓인다고 가정

        val r = (row + List(15){""}).take(15).toMutableList()
        r[6] = normalizeDate8(r[6]) // G: 체크인
        r[8] = normalizeDate8(r[8]) // I: 체크아웃

        val range = "${SheetsConfig.SHEET_NAME}!A$nextRow:O$nextRow"
        api.updateValues(
            SheetsConfig.SPREADSHEET_ID, range, t, "RAW",
            ValueRange(range = range, values = listOf(r))
        )
    }

    /** 백업(A41부터 쌓이는 영역)에 한 줄 추가 */
    suspend fun appendManualToBackup(row: List<String>) {
        val t = TokenProvider.bearer(token())
        val current = api.getValues(SheetsConfig.SPREADSHEET_ID, SheetsConfig.BACKUP_RANGE, t).values ?: emptyList()
        val nextRow = 41 + current.size // A41부터 백업 영역이라고 가정

        val r = (row + List(15){""}).take(15).toMutableList()
        r[6] = normalizeDate8(r[6]) // G
        r[8] = normalizeDate8(r[8]) // I

        val range = "${SheetsConfig.SHEET_NAME}!A$nextRow:O$nextRow"
        api.updateValues(
            SheetsConfig.SPREADSHEET_ID, range, t, "RAW",
            ValueRange(range = range, values = listOf(r))
        )
    }

    // ---------- ✅ 82calender 시트 덮어쓰기 ----------
    /**
     * PMS 동기화 결과(15열)로 82calender 시트를 통으로 갱신.
     * A2:O500 구간 초기화 후, A2부터 순차적으로 작성.
     */
    suspend fun uploadCalendarRows(rows2D: List<List<String>>) {
        val t = TokenProvider.bearer(token())

        val patched = rows2D.map { r0 ->
            val r = (r0 + List(15){""}).take(15).toMutableList()
            r[6] = normalizeDate8(r[6]) // G(체크인)
            r[8] = normalizeDate8(r[8]) // I(체크아웃)
            r.toList()
        }

        // 전체 초기화
        val empties = List(499) { List(15) { "" } } // A2~O500
        api.batchUpdate(
            SheetsConfig.SPREADSHEET_ID, t,
            BatchUpdateRequest(data = listOf(
                ValueRange(SheetsConfig.CALENDAR_RANGE, values = empties)
            ))
        )

        if (patched.isNotEmpty()) {
            val range = "${SheetsConfig.CALENDAR_SHEET}!A2:O${1 + patched.size}"
            api.updateValues(
                SheetsConfig.SPREADSHEET_ID, range, t, "RAW",
                ValueRange(range = range, values = patched)
            )
        }
    }

    // ---------- 내부 유틸 ----------
    private fun toRows(v: List<List<String>>): List<Row15> = v.map { r ->
        val s = (r + List(15){""}).take(15)
        Row15(s[0],s[1],s[2],s[3],s[4],s[5],s[6],s[7],s[8],s[9],s[10],s[11],s[12],s[13],s[14])
    }
}
