@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.capsuleapp.ui

import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.capsuleapp.pms.PmsAutomation
import com.example.capsuleapp.vm.CalendarViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 주간 예약 확인 화면.
 * - 바: 현재 투숙 중(오늘 ∈ [체크인, 체크아웃))은 주황색, 나머지는 파랑색 + 1dp 테두리.
 * - 바 클릭 → 상세 모달(게스트, 날짜, 타입/객실, 스왑 실행 버튼 포함).
 * - 스왑(만실): 타깃 방 예약을 소스 방으로 옮기고, 소스 예약을 타깃 방으로 옮김(PMS에서 수행).
 */
@Composable
fun WeeklyCalendarScreen(
    from: String?,
    days: Int?,
    onBack: () -> Unit
) {
    val vm: CalendarViewModel = viewModel()
    val state by vm.ui.collectAsStateWithLifecycle()

    // 최초 로드
    LaunchedEffect(from, days) {
        val start = parseLocalDateSafe(from)
        vm.load(start, (days ?: 7).coerceIn(1, 31))
    }

    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    // remember 계산 인자에는 Composable 호출을 넣지 않는다. (ctx, scope는 stable)
    val automation = remember(ctx) { PmsAutomation.get(ctx, scope) }

    val cellWidth = 80.dp
    val fixedTypeWidth = 140.dp
    val fixedRoomWidth = 90.dp
    val headerHeight = 36.dp
    val barHeight = 28.dp
    val dayFmt = DateTimeFormatter.ofPattern("MM-dd (E)")

    var modal: ModalInfo? by remember { mutableStateOf(null) }
    var logMsg by remember { mutableStateOf<String?>(null) }

    // 로그 콜백
    DisposableEffect(Unit) {
        automation.setUiLogger { s -> logMsg = s }
        onDispose { automation.setUiLogger(null) }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("주간 예약 확인하기") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                }
            )
        }
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            // 상단 요약/안내
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val rangeText = if (state.days.isNotEmpty()) {
                    val start = state.days.first().format(DateTimeFormatter.ISO_LOCAL_DATE)
                    val end = state.days.last().format(DateTimeFormatter.ISO_LOCAL_DATE)
                    "$start ~ $end"
                } else "-"
                Text("표시 구간: $rangeText", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = {
                    val start = state.days.firstOrNull()
                    vm.load(start, state.days.size.coerceAtLeast(7))
                }) { Text("새로고침") }
            }

            Divider()

            if (state.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) { Text("불러오는 중…") }
                return@Column
            }

            state.error?.let { err ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) { Text("오류: $err", color = Color(0xFFC62828)) }
                return@Column
            }

            if (state.days.isEmpty() || state.rooms.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) { Text("표시할 예약이 없습니다.", color = Color.Gray) }
                return@Column
            }

            // 가로 스크롤 상태
            val hScroll = rememberScrollState()

            // 헤더
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp)
            ) {
                HeaderCell("TYPE", fixedTypeWidth, headerHeight)
                HeaderCell("ROOM", fixedRoomWidth, headerHeight)

                Row(
                    modifier = Modifier
                        .horizontalScroll(hScroll)
                        .height(headerHeight)
                ) {
                    state.days.forEach { d ->
                        Box(
                            modifier = Modifier
                                .width(cellWidth)
                                .fillMaxHeight()
                                .background(Color(0xFFF3F4F6)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(d.format(dayFmt), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            Divider()

            // 바디
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                state.rooms.forEach { roomKey ->
                    val parts = roomKey.split(' ')
                    val type = parts.dropLast(1).joinToString(" ")
                    val room = parts.lastOrNull().orEmpty()

                    val rowHeight = maxOf(barHeight + 16.dp, 40.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .padding(vertical = 6.dp)
                    ) {
                        BodyCell(type, fixedTypeWidth)
                        BodyCell(room, fixedRoomWidth)

                        // 타임라인
                        Box(
                            modifier = Modifier
                                .horizontalScroll(hScroll)
                                .height(barHeight + 8.dp)
                                .fillMaxWidth()
                        ) {
                            // 배경 그리드
                            Row {
                                repeat(state.days.size) {
                                    Box(
                                        modifier = Modifier
                                            .width(cellWidth)
                                            .height(barHeight + 8.dp)
                                            .background(if (it % 2 == 0) Color(0xFFFFFFFF) else Color(0xFFFAFAFA))
                                    )
                                }
                            }

                            // 예약 바
                            val spans = state.spansByRoom[roomKey].orEmpty()
                            spans.forEach { sp ->
                                val (startIdx, len) = vm.barPositionFor(sp, state.days)
                                if (len <= 0) return@forEach

                                val today = LocalDate.now(ZoneId.of("Asia/Seoul"))
                                val isStayingNow = !today.isBefore(sp.checkIn) && today.isBefore(sp.checkOut)

                                Bar(
                                    left = cellWidth * startIdx,
                                    width = cellWidth * len,
                                    height = barHeight,
                                    guest = sp.guest,
                                    // 현재 투숙: 주황, 아니면 파랑
                                    color = if (isStayingNow) Color(0xFFF59E0B) else Color(0xFF3B82F6),
                                    border = true
                                ) {
                                    modal = ModalInfo(
                                        guest = sp.guest,
                                        checkIn = sp.checkIn,
                                        checkOut = sp.checkOut,
                                        type = sp.raw.E,
                                        room = sp.raw.D,
                                        raw = sp.raw
                                    )
                                }
                            }
                        }
                    }

                    Divider(thickness = 0.5.dp, color = Color(0xFFE0E0E0))
                }
            }
        }
    }

    // 상세 모달(스왑 실행 포함)
    modal?.let { m ->
        var targetRoom by remember { mutableStateOf("") }
        var targetType by remember { mutableStateOf(m.raw.E) } // 기본값: 동일 타입 교환

        AlertDialog(
            onDismissRequest = { modal = null },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        // 스왑 실행: targetRoom 필수
                        if (targetRoom.isBlank()) return@Button
                        // 현재 화면 데이터에서 타깃 룸의 예약(동일 기간에 걸친)을 찾아 ACCT(B열) 확보
                        val roomKey = "${targetType} $targetRoom"
                        val targetSpan = state.spansByRoom[roomKey]?.firstOrNull { sp ->
                            // 기간이 겹치는 것 하나(만실 가정)
                            sp.checkIn.isBefore(m.checkOut) && sp.checkOut.isAfter(m.checkIn)
                        }
                        val racnoTarget = targetSpan?.raw?.B ?: run {
                            // 만약 못 찾으면, 그래도 소스만 이동 시도(타깃은 빈방일 수도 있으니)
                            ""
                        }

                        val racnoSource = m.raw.B
                        val sourceRoom = m.room
                        val sourceType = m.raw.E

                        // 코루틴으로 실행
                        val fromLocal = state.days.firstOrNull()
                        val dayCount = state.days.size
                        val reload: () -> Unit = {
                            vm.load(fromLocal, dayCount)
                        }

                        // 로그 전달
                        automation.setUiLogger { s -> /* 필요시 상단에서 관찰 */ }

                        // 실행
                        scope.launch {
                            val ok = automation.swapRooms(
                                racnoSource = racnoSource,
                                sourceRoom = sourceRoom,
                                sourceType = sourceType,
                                racnoTarget = if (racnoTarget.isNotBlank()) racnoTarget else racnoSource,
                                targetRoom = targetRoom,
                                targetType = targetType
                            )
                            if (ok) {
                                // 스왑 성공 → 캘린더 재로딩
                                reload()
                            }
                            modal = null
                        }
                    }) { Text("스왑 실행") }

                    Button(onClick = { modal = null }) { Text("닫기") }
                }
            },
            title = { Text("예약 상세") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("게스트: ${m.guest}")
                    Text("체크인: ${m.checkIn}")
                    Text("체크아웃: ${m.checkOut}")
                    Text("타입/객실: ${m.type} / ${m.room}")
                    Spacer(Modifier.height(8.dp))
                    Text("다른 객실로 이동(스왑)")
                    Spacer(Modifier.height(4.dp))
                    LabeledInput("타깃 방 번호 (예: E5)", targetRoom) { targetRoom = it.uppercase() }
                    LabeledInput("타깃 타입 (예: MEN Domitory)", targetType) { targetType = it }
                }
            }
        )
    }
}

@Composable
private fun LabeledInput(label: String, value: String, onValue: (String) -> Unit) {
    Column {
        Text(label, fontWeight = FontWeight.SemiBold)
        androidx.compose.material3.OutlinedTextField(
            value = value,
            onValueChange = onValue,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private data class ModalInfo(
    val guest: String,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val type: String,
    val room: String,
    val raw: com.example.capsuleapp.model.Row15
)

// ----------- 작은 UI 헬퍼들 -----------

@Composable
private fun HeaderCell(text: String, width: Dp, height: Dp) {
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .background(Color(0xFFEDEFF2)),
        contentAlignment = Alignment.Center
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun BodyCell(text: String, width: Dp) {
    Box(
        modifier = Modifier
            .width(width)
            .height(32.dp),
        contentAlignment = Alignment.CenterStart
    ) { Text(text, modifier = Modifier.padding(start = 8.dp)) }
}

/** 바: 테두리 + 색상 지정 + 클릭 가능 */
@Composable
private fun Bar(
    left: Dp,
    width: Dp,
    height: Dp,
    guest: String,
    color: Color,
    border: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .wrapContentSize()
            .padding(start = left)
    ) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .background(color = color, shape = shape)
                .then(if (border) Modifier.border(1.dp, Color(0xFF111827), shape) else Modifier)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            androidx.compose.material3.TextButton(
                onClick = onClick,
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(
                    guest,
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    }
}

// 문자열 → LocalDate(안전)
private fun parseLocalDateSafe(s: String?): LocalDate? {
    if (s.isNullOrBlank()) return null
    return runCatching { LocalDate.parse(s) }.getOrNull()
}
