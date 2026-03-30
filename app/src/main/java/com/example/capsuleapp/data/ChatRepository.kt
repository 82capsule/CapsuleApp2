package com.example.capsuleapp.data

import com.example.capsuleapp.App
import com.example.capsuleapp.model.ChatMessage
import com.example.capsuleapp.model.ChatRoomInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class ChatRepository(
    private val api: SheetsApi = SheetsClient.api
) {
    private val CHAT_SPREADSHEET_ID = "1VvTuhUW750D89KSDzZi-fbXbnP33WcvQ6v4bsDnpiqI"

    private val INDEX_SHEET = "INDEX"
    // BUSY|{sheetName}|{yyyy-MM-dd HH:mm:ss}
    private val GLOBAL_BUSY_CELL = "$INDEX_SHEET!J1"

    private suspend fun token() = TokenProvider.bearer(TokenProvider.getAccessToken(App.app))

    // room(sheetName) -> INDEX row number (1-based)
    private var indexEnsured = false
    private var indexLoaded = false
    private val indexRowCache = mutableMapOf<String, Int>()

    // -----------------------------
    // INDEX helpers
    // -----------------------------
    private suspend fun ensureIndexSheetExists(t: String) {
        if (indexEnsured) return

        val meta = runCatching { api.getSpreadsheet(CHAT_SPREADSHEET_ID, t) }.getOrNull()
        val exists = meta?.sheets?.any { it.properties.title == INDEX_SHEET } == true

        if (!exists) {
            val req = SheetBatchRequest(
                requests = listOf(
                    SheetRequestItem(
                        addSheet = AddSheetProps(
                            properties = SheetProperties(title = INDEX_SHEET)
                        )
                    )
                )
            )
            runCatching { api.sheetOperations(CHAT_SPREADSHEET_ID, t, req) }

            val header = listOf(
                "Room", "LastUserMsg", "LastUserTime",
                "CallState", "CallRow", "CallReqTime",
                "LastReadTime", "UpdatedAt", "LastRow"
            )
            runCatching {
                api.appendValues(
                    CHAT_SPREADSHEET_ID,
                    "$INDEX_SHEET!A1:I1",
                    t,
                    "RAW",
                    ValueRange("$INDEX_SHEET!A1:I1", listOf(header))
                )
            }
            runCatching {
                api.updateValues(
                    CHAT_SPREADSHEET_ID,
                    GLOBAL_BUSY_CELL,
                    t,
                    "RAW",
                    ValueRange(GLOBAL_BUSY_CELL, listOf(listOf("")))
                )
            }
        }
        indexEnsured = true
    }

    private suspend fun loadIndexCacheIfNeeded(t: String) {
        if (indexLoaded) return
        ensureIndexSheetExists(t)

        indexRowCache.clear()
        val res = runCatching { api.getValues(CHAT_SPREADSHEET_ID, "$INDEX_SHEET!A2:A", t) }.getOrNull()
        val rows = res?.values ?: emptyList()
        rows.forEachIndexed { i, r ->
            val room = r.getOrNull(0).orEmpty()
            if (room.isNotBlank()) indexRowCache[room] = i + 2 // A2 -> row 2
        }
        indexLoaded = true
    }

    private fun parseRowFromUpdatedRange(updatedRange: String?): Int? {
        // "Room_101!A5:D5" or "'Room 101'!A5:D5"
        val s = updatedRange ?: return null
        val a1 = s.substringAfter("!", s).substringBefore(":", s)
        val m = Regex("""\D*(\d+)""").find(a1)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private suspend fun readSingleCell(t: String, rangeA1: String): String {
        val res = runCatching { api.getValues(CHAT_SPREADSHEET_ID, rangeA1, t) }.getOrNull()
        return res?.values?.firstOrNull()?.firstOrNull().orEmpty()
    }

    private suspend fun getOrCreateIndexRow(t: String, sheetName: String): Int {
        loadIndexCacheIfNeeded(t)
        val cached = indexRowCache[sheetName]
        if (cached != null) return cached

        val now = nowString()
        val row = listOf(sheetName, "", "", "", "", "", "", now, "1")
        val resp = runCatching {
            api.appendValues(
                CHAT_SPREADSHEET_ID,
                "$INDEX_SHEET!A:I",
                t,
                "RAW",
                ValueRange("$INDEX_SHEET!A:I", listOf(row))
            )
        }.getOrNull()

        val rowIndex = parseRowFromUpdatedRange(resp?.updates?.updatedRange) ?: 2
        indexRowCache[sheetName] = rowIndex
        return rowIndex
    }

    private suspend fun batchUpdateIndex(t: String, updates: List<Pair<String, String>>) {
        if (updates.isEmpty()) return
        val data = updates.map { (range, value) ->
            ValueRange(range, listOf(listOf(value)))
        }
        api.batchUpdate(CHAT_SPREADSHEET_ID, t, BatchUpdateRequest(data = data))
    }

    private fun parseChatMessages(sheetName: String, rows: List<List<String>>, startRow: Int): List<ChatMessage> {
        val msgs = mutableListOf<ChatMessage>()
        rows.forEachIndexed { idx, r ->
            val rowIndex = startRow + idx
            val am = r.getOrNull(0).orEmpty()
            val at = r.getOrNull(1).orEmpty()
            val um = r.getOrNull(2).orEmpty()
            val ut = r.getOrNull(3).orEmpty()

            if (am.isNotBlank()) msgs += ChatMessage(sheetName, "ADMIN", am, at, rowIndex)
            else if (um.isNotBlank()) msgs += ChatMessage(sheetName, "USER", um, ut, rowIndex)
        }
        return msgs
    }

    private suspend fun getLastRowFromIndex(t: String, sheetName: String): Int {
        val idxRow = getOrCreateIndexRow(t, sheetName)
        val lastRowStr = readSingleCell(t, "$INDEX_SHEET!I$idxRow")
        return lastRowStr.toIntOrNull() ?: 1
    }

    // -----------------------------
    // Public APIs
    // -----------------------------
    suspend fun createSheet(sheetName: String): Boolean {
        return try {
            val t = token()

            // 채팅 시트 생성 (이미 있으면 예외 -> 무시)
            val req = SheetBatchRequest(
                requests = listOf(
                    SheetRequestItem(addSheet = AddSheetProps(properties = SheetProperties(title = sheetName)))
                )
            )
            runCatching { api.sheetOperations(CHAT_SPREADSHEET_ID, t, req) }

            val header = listOf("관리자", "시간", "고객", "시간", "LastRead", "History", "Call_Req", "Call_Ans", "Call_End")
            runCatching {
                api.appendValues(CHAT_SPREADSHEET_ID, "$sheetName!A1:I1", t, "RAW", ValueRange("$sheetName!A1:I1", listOf(header)))
            }

            val now = nowString()
            runCatching {
                api.updateValues(CHAT_SPREADSHEET_ID, "$sheetName!E1", t, "RAW", ValueRange("$sheetName!E1", listOf(listOf(now))))
            }

            // INDEX 등록/갱신
            ensureIndexSheetExists(t)
            val idxRow = getOrCreateIndexRow(t, sheetName)
            batchUpdateIndex(t, listOf("$INDEX_SHEET!G$idxRow" to now, "$INDEX_SHEET!H$idxRow" to now))

            true
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun appendMessageAndGetRowIndex(sheetName: String, sender: String, message: String): Int {
        val t = token()
        val time = nowString()
        val row = if (sender == "ADMIN") listOf(message, time, "", "") else listOf("", "", message, time)

        val resp = api.appendValues(
            CHAT_SPREADSHEET_ID,
            "$sheetName!A:D",
            t,
            "RAW",
            ValueRange("$sheetName!A:D", listOf(row))
        )
        val appendedRow = parseRowFromUpdatedRange(resp.updates?.updatedRange) ?: -1

        val idxRow = getOrCreateIndexRow(t, sheetName)
        val updates = mutableListOf<Pair<String, String>>()
        updates += "$INDEX_SHEET!H$idxRow" to time
        if (appendedRow >= 2) updates += "$INDEX_SHEET!I$idxRow" to appendedRow.toString()

        if (sender == "USER") {
            updates += "$INDEX_SHEET!B$idxRow" to message
            updates += "$INDEX_SHEET!C$idxRow" to time
        }
        batchUpdateIndex(t, updates)

        return appendedRow
    }

    suspend fun sendMessage(sheetName: String, sender: String, message: String) {
        appendMessageAndGetRowIndex(sheetName, sender, message)
    }

    // ✅ 1채널 전화 요청: BUSY 락 + append 응답 기반 rowIndex 확정
    // 반환:
    //  >=2 : 성공(행 번호)
    //  -2  : 상담중(BUSY)
    //  -1  : 오류
    suspend fun requestCall(sheetName: String): Int {
        val t = token()
        ensureIndexSheetExists(t)

        // Busy 체크(낡은 락이면 해제)
        val busy = readSingleCell(t, GLOBAL_BUSY_CELL)
        if (busy.isNotBlank()) {
            val parts = busy.split("|")
            val busyTime = parts.getOrNull(2).orEmpty()
            if (!isRecently(busyTime, ttlSeconds = 15 * 60)) {
                runCatching {
                    api.updateValues(CHAT_SPREADSHEET_ID, GLOBAL_BUSY_CELL, t, "RAW", ValueRange(GLOBAL_BUSY_CELL, listOf(listOf(""))))
                }
            } else {
                return -2
            }
        }

        val time = nowString()

        // 1) 채팅 append -> rowIndex 확정
        val rowIndex = appendMessageAndGetRowIndex(sheetName, "USER", "📞 전화 상담을 요청했습니다.")
        if (rowIndex < 2) return -1

        // 2) G열(Call_Req)에 정확히 기록
        val gRange = "$sheetName!G$rowIndex"
        api.updateValues(
            CHAT_SPREADSHEET_ID,
            gRange,
            t,
            "RAW",
            ValueRange(gRange, listOf(listOf("::REQ_CALL::|$time")))
        )

        // 3) BUSY 락 설정
        val lockValue = "BUSY|$sheetName|$time"
        api.updateValues(CHAT_SPREADSHEET_ID, GLOBAL_BUSY_CELL, t, "RAW", ValueRange(GLOBAL_BUSY_CELL, listOf(listOf(lockValue))))
        val confirm = readSingleCell(t, GLOBAL_BUSY_CELL)
        if (confirm != lockValue) return -2

        // 4) INDEX 업데이트
        val idxRow = getOrCreateIndexRow(t, sheetName)
        batchUpdateIndex(
            t,
            listOf(
                "$INDEX_SHEET!D$idxRow" to "RINGING",
                "$INDEX_SHEET!E$idxRow" to rowIndex.toString(),
                "$INDEX_SHEET!F$idxRow" to time,
                "$INDEX_SHEET!H$idxRow" to time,
                "$INDEX_SHEET!I$idxRow" to rowIndex.toString()
            )
        )

        return rowIndex
    }

    suspend fun acceptCall(sheetName: String, rowIndex: Int) {
        if (rowIndex < 2) return
        val t = token()
        val time = nowString()

        val hRange = "$sheetName!H$rowIndex"
        api.updateValues(CHAT_SPREADSHEET_ID, hRange, t, "RAW", ValueRange(hRange, listOf(listOf("Answered|$time"))))

        appendMessageAndGetRowIndex(sheetName, "ADMIN", "📞 상담원이 연결되었습니다.")

        val idxRow = getOrCreateIndexRow(t, sheetName)
        batchUpdateIndex(
            t,
            listOf(
                "$INDEX_SHEET!D$idxRow" to "ANSWERED",
                "$INDEX_SHEET!H$idxRow" to time
            )
        )
    }

    suspend fun endCall(sheetName: String, rowIndex: Int) {
        if (rowIndex < 2) return
        val t = token()
        val time = nowString()

        val iRange = "$sheetName!I$rowIndex"
        api.updateValues(CHAT_SPREADSHEET_ID, iRange, t, "RAW", ValueRange(iRange, listOf(listOf("Ended|$time"))))

        val idxRow = getOrCreateIndexRow(t, sheetName)
        batchUpdateIndex(t, listOf("$INDEX_SHEET!D$idxRow" to "ENDED", "$INDEX_SHEET!H$idxRow" to time))

        // 내 방일 때만 BUSY 해제
        val busy = readSingleCell(t, GLOBAL_BUSY_CELL)
        if (busy.contains("|$sheetName|")) {
            runCatching {
                api.updateValues(CHAT_SPREADSHEET_ID, GLOBAL_BUSY_CELL, t, "RAW", ValueRange(GLOBAL_BUSY_CELL, listOf(listOf(""))))
            }
        }
    }

    // ✅ 프론트: 해당 방만 5초 폴링 + tail only
    fun pollMessages(sheetName: String): Flow<List<ChatMessage>> = flow {
        var lastEmit: List<ChatMessage> = emptyList()
        var lastFetchedRow = 2
        var loopCount = 0

        // 초기 1회 tail 로딩
        runCatching {
            val t = token()
            val lastRow = getLastRowFromIndex(t, sheetName)
            val startRow = maxOf(2, lastRow - 80)

            if (lastRow >= 2) {
                val res = api.getValues(CHAT_SPREADSHEET_ID, "$sheetName!A$startRow:F$lastRow", t)
                val rows = res.values ?: emptyList()
                val msgs = parseChatMessages(sheetName, rows, startRow)
                lastEmit = msgs
                emit(msgs)
            }
            lastFetchedRow = maxOf(2, lastRow + 1)
        }

        while (true) {
            loopCount++
            runCatching {
                val t = token()

                // 새 행만 가져오기
                val res = api.getValues(CHAT_SPREADSHEET_ID, "$sheetName!A$lastFetchedRow:F", t)
                val rows = res.values ?: emptyList()

                if (rows.isNotEmpty()) {
                    val newMsgs = parseChatMessages(sheetName, rows, lastFetchedRow)
                    val merged = lastEmit + newMsgs
                    if (merged != lastEmit) {
                        lastEmit = merged
                        emit(merged)
                    }
                    lastFetchedRow += rows.size

                    val idxRow = getOrCreateIndexRow(t, sheetName)
                    batchUpdateIndex(t, listOf("$INDEX_SHEET!I$idxRow" to (lastFetchedRow - 1).toString()))
                } else if (loopCount % 12 == 0) {
                    // 1분마다 tail refresh
                    val lastRow = getLastRowFromIndex(t, sheetName)
                    val startRow = maxOf(2, lastRow - 80)
                    if (lastRow >= 2) {
                        val res2 = api.getValues(CHAT_SPREADSHEET_ID, "$sheetName!A$startRow:F$lastRow", t)
                        val rows2 = res2.values ?: emptyList()
                        val msgs2 = parseChatMessages(sheetName, rows2, startRow)
                        if (msgs2 != lastEmit) {
                            lastEmit = msgs2
                            emit(msgs2)
                        }
                        lastFetchedRow = lastRow + 1
                    }
                }
            }
            delay(5000L)
        }
    }

    // ✅ 관리자 알림 체크: 방별 전체 시트 스캔 X, INDEX 한 번만
    // 반환 msgData:
    // - CALL: "room|CALL|rowIndex"
    // - MSG : "room|MSG|message"
    suspend fun checkNewMessages(lastCheckedTime: String): Pair<Boolean, String?> {
        val t = token()
        ensureIndexSheetExists(t)

        val res = runCatching { api.getValues(CHAT_SPREADSHEET_ID, "$INDEX_SHEET!A2:I", t) }.getOrNull()
        val rows = res?.values ?: emptyList()
        if (rows.isEmpty()) return false to null

        // 전화(RINGING) 우선
        for (r in rows) {
            val room = r.getOrNull(0).orEmpty()
            val callState = r.getOrNull(3).orEmpty()
            val callRow = r.getOrNull(4).orEmpty()
            val callTime = r.getOrNull(5).orEmpty()

            if (room.isNotBlank() && callState == "RINGING" && callRow.isNotBlank() && isRecently(callTime, ttlSeconds = 120)) {
                return true to "$room|CALL|$callRow"
            }
        }

        // 일반 메시지
        var newestMsgTime = lastCheckedTime
        var newestPayload: String? = null

        for (r in rows) {
            val room = r.getOrNull(0).orEmpty()
            val lastUserMsg = r.getOrNull(1).orEmpty()
            val lastUserTime = r.getOrNull(2).orEmpty()

            if (room.isNotBlank() && lastUserMsg.isNotBlank() && lastUserTime > newestMsgTime) {
                newestMsgTime = lastUserTime
                newestPayload = "$room|MSG|$lastUserMsg"
            }
        }

        return if (newestPayload != null) true to newestPayload else false to null
    }

    suspend fun getChatRooms(): List<String> {
        return try {
            val t = token()
            val res = api.getSpreadsheet(CHAT_SPREADSHEET_ID, t)
            res.sheets?.map { it.properties.title }?.filter { it.contains("_") && it != INDEX_SHEET } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ✅ 관리자 목록도 INDEX 기반(가볍게)
    suspend fun getChatRoomsWithUnread(): List<ChatRoomInfo> {
        return try {
            val t = token()
            ensureIndexSheetExists(t)
            loadIndexCacheIfNeeded(t)

            val rooms = getChatRooms()
            rooms.forEach { room -> getOrCreateIndexRow(t, room) }

            val res = api.getValues(CHAT_SPREADSHEET_ID, "$INDEX_SHEET!A2:I", t)
            val rows = res.values ?: emptyList()

            val list = mutableListOf<ChatRoomInfo>()
            rows.forEach { r ->
                val room = r.getOrNull(0).orEmpty()
                if (room.isBlank() || !room.contains("_")) return@forEach

                val lastUserMsg = r.getOrNull(1).orEmpty()
                val lastUserTime = r.getOrNull(2).orEmpty()
                val callState = r.getOrNull(3).orEmpty()
                val callReqTime = r.getOrNull(5).orEmpty()
                val lastRead = r.getOrNull(6).orEmpty()

                val unread = if (lastUserTime.isNotBlank() && lastRead.isNotBlank() && lastUserTime > lastRead) 1 else 0
                val displayMsg = if (callState == "RINGING") "::REQ_CALL::" else lastUserMsg
                val updated = if (callState == "RINGING") callReqTime.ifBlank { lastUserTime } else lastUserTime

                list += ChatRoomInfo(room, displayMsg, unread, updated)
            }
            list.sortedByDescending { it.lastUpdated }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun updateLastReadTime(sheetName: String) {
        runCatching {
            val t = token()
            val now = nowString()
            api.updateValues(CHAT_SPREADSHEET_ID, "$sheetName!E1", t, "RAW", ValueRange("$sheetName!E1", listOf(listOf(now))))

            ensureIndexSheetExists(t)
            val idxRow = getOrCreateIndexRow(t, sheetName)
            batchUpdateIndex(t, listOf("$INDEX_SHEET!G$idxRow" to now, "$INDEX_SHEET!H$idxRow" to now))
        }
    }

    suspend fun updateMessage(sheetName: String, rowIndex: Int, sender: String, oldMsg: String, newMsg: String) {
        val t = token()
        api.updateValues(CHAT_SPREADSHEET_ID, "$sheetName!F$rowIndex", t, "RAW", ValueRange("$sheetName!F$rowIndex", listOf(listOf("원본: $oldMsg"))))
        val target = if (sender == "ADMIN") "$sheetName!A$rowIndex" else "$sheetName!C$rowIndex"
        api.updateValues(CHAT_SPREADSHEET_ID, target, t, "RAW", ValueRange(target, listOf(listOf(newMsg))))
    }

    private fun nowString(): String =
        LocalDateTime.now(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))

    private fun isRecently(timeStr: String, ttlSeconds: Long): Boolean {
        if (timeStr.isBlank()) return false
        return try {
            val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            val t = LocalDateTime.parse(timeStr, fmt)
            val now = LocalDateTime.now(ZoneId.of("Asia/Seoul"))
            val diff = ChronoUnit.SECONDS.between(t, now)
            diff in -10..ttlSeconds
        } catch (_: Exception) {
            false
        }
    }
}
