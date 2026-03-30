package com.example.capsuleapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.capsuleapp.data.SheetsRepository
import com.example.capsuleapp.model.GridEntry
import com.example.capsuleapp.model.Row15
import com.example.capsuleapp.pms.SearchFilters
import com.example.capsuleapp.vm.TopTab
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class ManualTarget { MAIN, BACKUP }

@Composable
fun RoomGridScreen(
    rows: List<Row15>,
    entries: List<GridEntry>,
    selectedTab: TopTab,
    logs: List<String>,
    onTabChange: (TopTab) -> Unit,
    onClearLogs: () -> Unit,
    onLog: (String) -> Unit,
    onClick: (Int) -> Unit,
    onOneClickRun: () -> Unit,
    onSearchRun: (SearchFilters) -> Unit,
    onOpenWeeklyCalendar: (from: String?, days: Int) -> Unit,
    onSwitchToFront: () -> Unit,
    onOpenChatList: () -> Unit // ✅ 신규: 채팅 목록 이동 콜백
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showSearch by remember { mutableStateOf(false) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text("메뉴", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                NavigationDrawerItem(
                    label = { Text("체크인 현황") },
                    selected = !showSearch && selectedTab == TopTab.CHECKIN,
                    onClick = { showSearch = false; onTabChange(TopTab.CHECKIN); scope.launch { drawerState.close() } },
                    colors = NavigationDrawerItemDefaults.colors()
                )
                NavigationDrawerItem(
                    label = { Text("수기 예약 등록") },
                    selected = !showSearch && selectedTab == TopTab.MANUAL,
                    onClick = { showSearch = false; onTabChange(TopTab.MANUAL); scope.launch { drawerState.close() } }
                )
                NavigationDrawerItem(
                    label = { Text("원-클릭 예약 등록") },
                    selected = !showSearch && selectedTab == TopTab.ONE_CLICK,
                    onClick = { showSearch = false; onTabChange(TopTab.ONE_CLICK); scope.launch { drawerState.close() } }
                )
                NavigationDrawerItem(
                    label = { Text("예약 검색") },
                    selected = showSearch,
                    onClick = { showSearch = true; scope.launch { drawerState.close() } }
                )
                NavigationDrawerItem(
                    label = { Text("주간 예약 확인하기") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenWeeklyCalendar(null, 7)
                    }
                )

                // ✅ 신규 메뉴: 관리자 채팅 목록
                NavigationDrawerItem(
                    label = { Text("💬 채팅 상담 관리") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenChatList()
                    }
                )

                Spacer(Modifier.weight(1f))
                Divider()

                NavigationDrawerItem(
                    label = { Text("📢 게스트 모드 전환", fontWeight = FontWeight.Bold, color = Color(0xFF1976D2)) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onSwitchToFront()
                    },
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    ) {
        Scaffold(
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start
                ) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        Icon(Icons.Filled.Menu, contentDescription = "메뉴")
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(if (showSearch) "예약 검색" else tabTitle(selectedTab), style = MaterialTheme.typography.titleLarge)
                }
            },
            bottomBar = {
                TerminalPanel(
                    logs = logs,
                    onClear = onClearLogs
                )
            }
        ) { inner ->
            if (showSearch) {
                SearchPanel(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .padding(16.dp),
                    onRun = onSearchRun,
                    onClose = { showSearch = false }
                )
            } else {
                when (selectedTab) {
                    TopTab.CHECKIN -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(inner)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text("객실 상태 현황", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(12.dp))

                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(120.dp),
                                contentPadding = PaddingValues(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(
                                    entries,
                                    span = { _, e -> if (e is GridEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) }
                                ) { _, entry ->
                                    when (entry) {
                                        is GridEntry.Header -> {
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF37474F),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 8.dp, bottom = 4.dp)
                                            )
                                        }
                                        is GridEntry.Item -> {
                                            val r = rows.getOrNull(entry.index) ?: return@itemsIndexed
                                            val isCheckedIn = r.O.trim() == "체크인"

                                            Card(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(96.dp)
                                                    .clickable { onClick(entry.index) },
                                                colors = CardDefaults.cardColors(containerColor = Color(0xFFF7F7F9)),
                                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(r.D.ifEmpty { "(미배정)" }, fontWeight = FontWeight.Bold)
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(10.dp)
                                                                .background(
                                                                    color = if (isCheckedIn) Color(0xFF27AE60) else Color(0xFFBDBDBD),
                                                                    shape = CircleShape
                                                                )
                                                        )
                                                        Text(r.E, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                                                    }
                                                    val dateText = if (r.G.isNotBlank() && r.I.isNotBlank()) "${r.G} → ${r.I}" else r.G
                                                    Text(text = dateText, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    TopTab.MANUAL -> {
                        ManualEntryTab(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(inner)
                        )
                    }

                    TopTab.ONE_CLICK -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(inner)
                                .padding(16.dp)
                        ) {
                            Text("원-클릭 예약 등록", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(12.dp))
                            Text("PMS 조회 → 오늘자 결과 A2:O 영역 덮어쓰기 (체크인 보존)")
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = onOneClickRun) { Text("오늘자 원-클릭 업로드 실행") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPanel(
    modifier: Modifier,
    onRun: (SearchFilters) -> Unit,
    onClose: () -> Unit
) {
    var checkInFrom by remember { mutableStateOf("") }
    var checkInTo   by remember { mutableStateOf("") }
    var guestName   by remember { mutableStateOf("") }
    var bookingNo   by remember { mutableStateOf("") }
    var acctNo      by remember { mutableStateOf("") }
    var excludeCheckedIn by remember { mutableStateOf(false) }

    Column(modifier) {
        Text("예약 검색", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LabeledField("체크인 From(yyyy-mm-dd)", checkInFrom) { checkInFrom = it }
            LabeledField("체크인 To(yyyy-mm-dd)",   checkInTo)   { checkInTo = it }
            LabeledField("이름(투숙객)",           guestName)   { guestName = it }
            LabeledField("예약번호",               bookingNo)   { bookingNo = it }
            LabeledField("ACCT 번호",             acctNo)      { acctNo = it }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = excludeCheckedIn, onCheckedChange = { excludeCheckedIn = it })
                Spacer(Modifier.width(6.dp))
                Text("체크인 내역 제외")
            }

            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val canSearch = listOf(checkInFrom, checkInTo, guestName, bookingNo, acctNo).any { it.isNotBlank() } || excludeCheckedIn
                Button(
                    enabled = canSearch,
                    onClick = {
                        onRun(
                            SearchFilters(
                                checkInFrom = checkInFrom.ifBlank { null },
                                checkInTo = checkInTo.ifBlank { null },
                                guestName = guestName.ifBlank { null },
                                bookingNo = bookingNo.ifBlank { null },
                                acctNo = acctNo.ifBlank { null },
                                excludeCheckedIn = excludeCheckedIn
                            )
                        )
                    }
                ) { Text("조회") }

                OutlinedButton(onClick = onClose) { Text("닫기") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualEntryTab(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val repo = remember { SheetsRepository() }

    var target by remember { mutableStateOf(ManualTarget.MAIN) }

    var A by remember { mutableStateOf("") }
    var B by remember { mutableStateOf("") }
    var C by remember { mutableStateOf("") }
    var D by remember { mutableStateOf("") }
    var E by remember { mutableStateOf("MEN Domitory") }
    var F by remember { mutableStateOf("") }
    var G by remember { mutableStateOf("") }
    var H by remember { mutableStateOf("") }
    var I by remember { mutableStateOf("") }
    var J by remember { mutableStateOf("") }
    var K by remember { mutableStateOf("") }
    var L by remember { mutableStateOf("") }
    var M by remember { mutableStateOf("") }
    var N by remember { mutableStateOf("") }
    var O by remember { mutableStateOf("대기중") }

    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    val typeOptions = listOf(
        "MEN Domitory",
        "MEN Domitory 08",
        "WOMEN Domitory",
        "WOMEN Domitory 10"
    )
    var typeMenuExpanded by remember { mutableStateOf(false) }

    fun row15(): List<String> = listOf(A,B,C,D,E,F,G,H,I,J,K,L,M,N,O)

    fun clearAll() {
        A=""; B=""; C=""; D=""
        E="MEN Domitory"; F=""
        G=""; H=""; I=""
        J=""; K=""
        L=""; M=""; N=""
        O="대기중"
    }

    Column(modifier = modifier.padding(16.dp)) {
        Text("수기 예약 등록", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("등록 대상을 먼저 선택하세요. (메인/백업이 확실히 구분되도록 버튼을 분리했습니다)")

        Spacer(Modifier.height(12.dp))

        TabRow(selectedTabIndex = if (target == ManualTarget.MAIN) 0 else 1) {
            Tab(
                selected = target == ManualTarget.MAIN,
                onClick = { target = ManualTarget.MAIN },
                text = { Text("메인 등록") }
            )
            Tab(
                selected = target == ManualTarget.BACKUP,
                onClick = { target = ManualTarget.BACKUP },
                text = { Text("백업 등록") }
            )
        }

        Spacer(Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            item { LabeledField("A. 예약 날짜", A) { A = it } }
            item { LabeledField("B. ACCT 넘버", B) { B = it } }
            item { LabeledField("C. 예약번호", C) { C = it } }
            item { LabeledField("D. 방 번호", D) { D = it } }

            item {
                Text("E. 도미토리 타입", fontWeight = FontWeight.SemiBold)
                ExposedDropdownMenuBox(
                    expanded = typeMenuExpanded,
                    onExpandedChange = { typeMenuExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = E,
                        onValueChange = { },
                        readOnly = true,
                        label = { Text("도미토리 타입") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeMenuExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = typeMenuExpanded,
                        onDismissRequest = { typeMenuExpanded = false }
                    ) {
                        typeOptions.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt) },
                                onClick = { E = opt; typeMenuExpanded = false }
                            )
                        }
                    }
                }
            }

            item { LabeledField("F. 인원수", F) { F = it } }
            item { LabeledField("G. 체크인 (yyyy-mm-dd/8자리)", G) { G = it } }
            item { LabeledField("H. 숙박일수", H) { H = it } }
            item { LabeledField("I. 체크아웃 (yyyy-mm-dd/8자리)", I) { I = it } }
            item { LabeledField("J. 성인", J) { J = it } }
            item { LabeledField("K. 아동", K) { K = it } }
            item { LabeledField("L. 예약자명", L) { L = it } }
            item { LabeledField("M. 채널", M) { M = it } }
            item { LabeledField("N. 손님명", N) { N = it } }
            item { LabeledField("O. 상태", O) { O = it } }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { clearAll() }
                    ) { Text("초기화") }

                    when (target) {
                        ManualTarget.MAIN -> {
                            Button(
                                enabled = !busy,
                                onClick = {
                                    val row = row15()
                                    scope.launch {
                                        busy = true; msg = null
                                        try {
                                            withContext(Dispatchers.IO) {
                                                repo.appendManualToMain(row)
                                            }
                                            msg = "✅ 메인 시트에 추가 완료"
                                        } catch (e: Throwable) {
                                            msg = "❌ 메인 추가 실패: ${e.message}"
                                        } finally { busy = false }
                                    }
                                }
                            ) { Text(if (busy) "처리중..." else "메인에 등록") }
                        }
                        ManualTarget.BACKUP -> {
                            Button(
                                enabled = !busy,
                                onClick = {
                                    val row = row15()
                                    scope.launch {
                                        busy = true; msg = null
                                        try {
                                            withContext(Dispatchers.IO) {
                                                repo.appendManualToBackup(row)
                                            }
                                            msg = "✅ 백업 시트에 추가 완료"
                                        } catch (e: Throwable) {
                                            msg = "❌ 백업 추가 실패: ${e.message}"
                                        } finally { busy = false }
                                    }
                                }
                            ) { Text(if (busy) "처리중..." else "백업에 등록") }
                        }
                    }
                }
            }

            if (msg != null) {
                item {
                    Spacer(Modifier.height(8.dp))
                    val ok = msg!!.contains("완료")
                    Text(msg!!, color = if (ok) Color(0xFF2E7D32) else Color(0xFFC62828))
                }
            }
        }
    }
}

@Composable
private fun LabeledField(label: String, value: String, onChange: (String) -> Unit) {
    Column {
        Text(label, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun TerminalPanel(
    logs: List<String>,
    onClear: () -> Unit,
) {
    val listState = rememberAutoScrollState(logs.size)
    val clipboard = LocalClipboardManager.current

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Terminal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(logs.joinToString("\n"))) }) { Text("복사") }
                TextButton(onClick = onClear) { Text("클리어") }
            }
        }
        Divider()
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            if (logs.isEmpty()) {
                item { Text("로그가 없습니다.", color = Color.Gray) }
            } else {
                items(logs) { line -> Text(line) }
            }
        }
    }
}

@Composable
private fun rememberAutoScrollState(itemCount: Int): LazyListState {
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(itemCount) { if (itemCount > 0) state.scrollToItem(itemCount - 1) }
    return state
}

private fun tabTitle(tab: TopTab): String = when (tab) {
    TopTab.CHECKIN -> "체크인 현황"
    TopTab.MANUAL -> "수기 예약 등록"
    TopTab.ONE_CLICK -> "원-클릭 예약 등록"
}