package com.example.capsuleapp.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.capsuleapp.data.SheetsRepository
import com.example.capsuleapp.model.Row15
import com.example.capsuleapp.model.GridEntry
import com.example.capsuleapp.model.GridEntry.Header
import com.example.capsuleapp.model.GridEntry.Item
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class TopTab { CHECKIN, MANUAL, ONE_CLICK }

data class UiState(
    val signedIn: Boolean = false,
    val blocking: Boolean = false,
    val blockingText: String = "",
    /** 그리드에 표시되는 행 */
    val rows: List<Row15> = emptyList(),
    /** 섹션 헤더 + 아이템 entries */
    val entries: List<GridEntry> = emptyList(),
    /** 사용중인 객실(메인+백업 전체) */
    val usedRooms: Set<String> = emptySet(),
    /** 표시 인덱스 → 메인 시트 원본 인덱스(없으면 -1) */
    val displayToMainIndex: IntArray = intArrayOf(),
    /** ✅ 상단 탭 */
    val selectedTab: TopTab = TopTab.CHECKIN,
    /** ✅ 하단 터미널 로그 */
    val logs: List<String> = emptyList()
)

class MainViewModel(
    private val repo: SheetsRepository = SheetsRepository()
) : ViewModel() {

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    fun setSignedIn(v: Boolean) {
        _ui.update { it.copy(signedIn = v) }
    }

    /** ✅ 탭 전환 */
    fun setTab(tab: TopTab) {
        _ui.update { it.copy(selectedTab = tab) }
    }

    /** ✅ 로그 클리어 */
    fun clearLogs() {
        _ui.update { it.copy(logs = emptyList()) }
    }

    /** ✅ 로그 추가 (최대 500줄 유지) */
    fun appendLog(msg: String) {
        _ui.update {
            val next = (it.logs + msg).takeLast(500)
            it.copy(logs = next)
        }
    }

    fun load() {
        viewModelScope.launch {
            _ui.update { it.copy(blocking = true, blockingText = "스프레드시트 불러오는 중…") }

            val bundle = repo.load()

            // 0) usedRooms 집계
            val usedRooms = (bundle.main + bundle.backup)
                .mapNotNull { it.D.trim().takeIf { s -> s.isNotEmpty() } }
                .toSet()

            // 1) 메인 우선 중복 제거(객실번호 D 기준)
            val seen = HashSet<String>()
            val dedupRows = ArrayList<Row15>()
            val mapDisplayToMain = ArrayList<Int>()

            bundle.main.forEachIndexed { mainIdx, r ->
                val room = r.D.trim()
                if (room.isNotEmpty()) {
                    if (seen.add(room)) {
                        dedupRows += r
                        mapDisplayToMain += mainIdx
                    }
                } else {
                    dedupRows += r
                    mapDisplayToMain += mainIdx
                }
            }
            bundle.backup.forEach { r ->
                val room = r.D.trim()
                if (room.isNotEmpty()) {
                    if (seen.add(room)) {
                        dedupRows += r
                        mapDisplayToMain += -1
                    }
                } else {
                    dedupRows += r
                    mapDisplayToMain += -1
                }
            }

            // 2) 타입 그룹핑 + 섹션 생성
            val finalRows = ArrayList<Row15>()
            val finalMap  = ArrayList<Int>()
            val entries   = ArrayList<GridEntry>()

            val groups: Map<TypeCat, MutableList<Pair<Int, Row15>>> =
                linkedMapOf<TypeCat, MutableList<Pair<Int, Row15>>>(
                    TypeCat.MEN to mutableListOf(),
                    TypeCat.MEN08 to mutableListOf(),
                    TypeCat.WOMEN to mutableListOf(),
                    TypeCat.WOMEN10 to mutableListOf(),
                    TypeCat.OTHER to mutableListOf()
                )

            dedupRows.forEachIndexed { displayIdx, row ->
                val cat = detectType(row.E)
                groups.getValue(cat).add(displayIdx to row)
            }

            val order = listOf(TypeCat.MEN, TypeCat.MEN08, TypeCat.WOMEN, TypeCat.WOMEN10, TypeCat.OTHER)
            order.forEach { cat ->
                val list = groups.getValue(cat)
                if (list.isEmpty()) return@forEach

                entries += Header(cat.title)

                val sorted = list.sortedWith(compareBy(
                    { roomSortKey(it.second.D).first },
                    { roomSortKey(it.second.D).second }
                ))
                sorted.forEach { (origDisplayIdx, row) ->
                    finalRows += row
                    finalMap  += mapDisplayToMain[origDisplayIdx]
                    entries   += Item(finalRows.lastIndex)
                }
            }

            _ui.update {
                it.copy(
                    blocking = false,
                    blockingText = "",
                    rows = finalRows,
                    entries = entries,
                    usedRooms = usedRooms,
                    displayToMainIndex = finalMap.toIntArray()
                )
            }
        }
    }

    /** 표시 인덱스 기준 변경 처리 */
    fun changeRoom(displayIdx: Int, newRoom: String) {
        viewModelScope.launch {
            val state = _ui.value
            if (displayIdx !in state.rows.indices) return@launch

            val row = state.rows[displayIdx]
            val mainIdx = state.displayToMainIndex.getOrNull(displayIdx) ?: -1

            _ui.update { it.copy(blocking = true, blockingText = "객실 변경 중…") }

            if (mainIdx >= 0) {
                repo.updateMainRoom(mainIdx, newRoom)
                repo.updateBackupRoomByKey(row.C, row.G, newRoom)
            } else {
                repo.updateBackupRoomByKey(row.C, row.G, newRoom)
            }

            load()
        }
    }

    fun changeDates(displayIdx: Int, cin: String, cout: String) {
        viewModelScope.launch {
            val state = _ui.value
            if (displayIdx !in state.rows.indices) return@launch

            val row = state.rows[displayIdx]
            val mainIdx = state.displayToMainIndex.getOrNull(displayIdx) ?: -1

            _ui.update { it.copy(blocking = true, blockingText = "날짜 변경 중…") }

            if (mainIdx >= 0) {
                repo.updateMainDates(mainIdx, cin, cout)
                repo.updateBackupDatesByKey(row.C, cin, cout)
            } else {
                repo.updateBackupDatesByKey(row.C, cin, cout)
            }

            load()
        }
    }

    // --- 내부 유틸 ---
    private enum class TypeCat(val title: String) {
        MEN("MEN Domitory"),
        MEN08("MEN Domitory 08"),
        WOMEN("WOMEN Domitory"),
        WOMEN10("WOMEN Domitory 10"),
        OTHER("기타")
    }
    private fun detectType(raw: String): TypeCat {
        val s = raw.trim().lowercase(Locale.ROOT)
            .replace("dormitory", "domitory")
            .replace(Regex("\\s+"), " ")
        return when {
            s == "men domitory" -> TypeCat.MEN
            s == "men domitory 08" || s == "men domitory08" -> TypeCat.MEN08
            s == "women domitory" -> TypeCat.WOMEN
            s == "women domitory 10" || s == "women domitory10" -> TypeCat.WOMEN10
            else -> TypeCat.OTHER
        }
    }
    private fun roomSortKey(room: String): Pair<Char, Int> {
        val r = room.trim().uppercase(Locale.ROOT)
        if (r.isEmpty()) return 'Z' to Int.MAX_VALUE
        val c = r.first()
        val n = r.drop(1).toIntOrNull() ?: Int.MAX_VALUE
        return c to n
    }
}
