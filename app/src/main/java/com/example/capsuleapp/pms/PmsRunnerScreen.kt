package com.example.capsuleapp.pms

import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SearchFilters(
    val checkInFrom: String? = null,
    val checkInTo: String? = null,
    val guestName: String? = null,
    val bookingNo: String? = null,
    val acctNo: String? = null,
    val excludeCheckedIn: Boolean = false
)

@Composable
fun PmsRunnerScreen(
    mode: String,          // "room" | "dates" | "oneclick" | "search"
    racno: String,
    newRoom: String?,
    cin: String,           // yyyy-mm-dd
    cout: String,          // yyyy-mm-dd
    onLog: (String) -> Unit,
    onDone: () -> Unit,
    searchFilters: SearchFilters? = null
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val automation = remember { PmsAutomation.get(ctx, scope) }

    var running by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    // 미리보기 상태
    var previewRows by remember { mutableStateOf<List<PmsAutomation.PmsObj>>(emptyList()) }
    var showPreview by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }

    LaunchedEffect(mode, racno, newRoom, cin, cout, searchFilters) {
        scope.launch(Dispatchers.Main) {
            try {
                automation.setUiLogger(onLog)
                onLog("▶ PMS 자동화 시작: mode=$mode")

                if (!automation.login()) {
                    onLog("✖ 로그인 실패")
                    error = "로그인 실패"
                    running = false
                    if (mode != "oneclick" && mode != "search") onDone()
                    return@launch
                }
                onLog("✔ 로그인 시도 완료")

                when (mode) {
                    "room" -> {
                        val opened = automation.openDetailByAcct(racno)
                        if (!opened) {
                            onLog("✖ 상세 페이지 열기 실패 (racno=$racno)")
                            error = "상세 열기 실패"
                        } else {
                            val ok1 = newRoom?.let { automation.changeRoom(it) } ?: false
                            onLog(if (ok1) "✔ 객실 선택: $newRoom" else "✖ 객실 선택 실패: $newRoom")
                            val saved = automation.save()
                            onLog(if (saved) "✔ 저장 완료" else "✖ 저장 실패/타임아웃")
                        }
                        running = false
                        onLog("■ 자동화 종료")
                        onDone()
                    }

                    "dates" -> {
                        val opened = automation.openDetailByAcct(racno)
                        if (!opened) {
                            onLog("✖ 상세 페이지 열기 실패 (racno=$racno)")
                            error = "상세 열기 실패"
                        } else {
                            val ok2 = automation.changeDates(cin, cout)
                            onLog(if (ok2) "✔ 날짜 입력: $cin ~ $cout" else "✖ 날짜 입력 실패: $cin ~ $cout")
                            val saved = automation.save()
                            onLog(if (saved) "✔ 저장 완료" else "✖ 저장 실패/타임아웃")
                        }
                        running = false
                        onLog("■ 자동화 종료")
                        onDone()
                    }

                    "oneclick" -> {
                        onLog("▶ 원-클릭 미리보기: $cin ~ $cout (업로드 전)")
                        val rows = automation.fetchPmsRows(cin, cout)
                        onLog("✔ PMS 조회 완료: ${rows.size}건")
                        previewRows = rows
                        showPreview = true
                        running = false
                        if (rows.isEmpty()) onLog("⚠ 조회 0건 (업로드 비활성)")
                        onLog("■ 자동화 대기 (미리보기 표시 중)")
                    }

                    "search" -> {
                        val f = searchFilters ?: SearchFilters()
                        onLog("▶ 예약 검색 실행: $f")
                        val rows = automation.fetchPmsRowsByFilters(
                            checkInFrom = f.checkInFrom,
                            checkInTo = f.checkInTo,
                            guestName = f.guestName,
                            bookingNo = f.bookingNo,
                            acctNo = f.acctNo,
                            excludeCheckedIn = f.excludeCheckedIn
                        )
                        onLog("✔ PMS 검색 결과: ${rows.size}건")
                        previewRows = rows
                        showPreview = true
                        running = false
                        if (rows.isEmpty()) onLog("⚠ 결과 0건")
                        onLog("■ 자동화 대기 (미리보기 표시 중)")
                    }

                    else -> {
                        onLog("⚠ 지원되지 않는 모드: $mode")
                        running = false
                        onLog("■ 자동화 종료")
                        onDone()
                    }
                }
            } catch (t: Throwable) {
                error = t.message ?: t.toString()
                onLog("✖ 예외: $error")
                running = false
                if (mode != "oneclick" && mode != "search") {
                    onLog("■ 자동화 종료")
                    onDone()
                }
            } finally {
                automation.setUiLogger(null)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        // 자동화용 숨김 WebView
        HiddenWebViewHost(webView = automation.obtainView())

        if (running) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        error?.let { e ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("에러: $e")
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    onLog("■ 자동화 종료(에러로 닫힘)")
                    onDone()
                }) { Text("닫기") }
            }
        }

        if (!running && showPreview) {
            PmsPreviewPanel(
                rows = previewRows,
                uploading = uploading,
                onUpload = {
                    // ⛳ 여기서 rememberCoroutineScope()를 새로 호출하지 말고,
                    // 위에서 만든 scope를 그대로 사용한다.
                    scope.launch {
                        uploading = true
                        try {
                            // 이름 중복 순번 부여
                            val total = HashMap<String, Int>(); val cur = HashMap<String, Int>()
                            previewRows.forEach { total[it.N] = (total[it.N] ?: 0) + 1 }
                            val patched = previewRows.map {
                                if ((total[it.N] ?: 0) > 1) {
                                    val idx = (cur[it.N] ?: 0) + 1; cur[it.N] = idx
                                    it.copy(N = "${it.N} $idx")
                                } else it
                            }
                            val rows2D = patched.map { r ->
                                listOf(r.A,r.B,r.C,r.D,r.E,r.F,r.G,r.H,r.I,r.J,r.K,r.L,r.M,r.N,r.O)
                            }

                            onLog("⏫ 시트 업로드 시작")
                            val repo = com.example.capsuleapp.data.SheetsRepository()
                            withContext(Dispatchers.IO) {
                                repo.uploadRowsPreservingCheckin(rows2D)
                            }
                            onLog("✔ 시트 업로드 완료")
                        } catch (e: Throwable) {
                            onLog("✖ 업로드 실패: ${e.message}")
                        } finally {
                            uploading = false
                        }
                    }
                },
                onClose = {
                    onLog("■ 자동화 종료(미리보기 닫기)")
                    onDone()
                }
            )
        }
    }
}

@Composable
private fun HiddenWebViewHost(webView: WebView) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.layoutParams = ViewGroup.LayoutParams(1, 1)
            webView
        }
    )
}

/* --------- 미리보기 UI ---------- */

@Composable
private fun PmsPreviewPanel(
    rows: List<PmsAutomation.PmsObj>,
    uploading: Boolean,
    onUpload: () -> Unit,
    onClose: () -> Unit
) {
    val hScroll = rememberScrollState()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        val tableHeight = (maxHeight - 140.dp).coerceAtLeast(200.dp)

        Column(Modifier.fillMaxSize()) {
            Text(
                text = "PMS 결과 미리보기 (${rows.size}건)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(tableHeight)
                    .horizontalScroll(hScroll)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    TableHeader()
                    Divider()
                    LazyColumn {
                        items(rows) { r ->
                            TableRow(r)
                            Divider()
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(onClick = onClose) { Text("닫기") }
                Spacer(Modifier.width(12.dp))
                Button(
                    enabled = rows.isNotEmpty() && !uploading,
                    onClick = onUpload
                ) {
                    Text(if (uploading) "업로드 중..." else "시트로 업로드")
                }
            }
        }
    }
}

@Composable
private fun TableHeader() {
    Row(Modifier.padding(vertical = 6.dp)) {
        HeaderCell("A", 100.dp)
        HeaderCell("B", 100.dp)
        HeaderCell("C", 140.dp)
        HeaderCell("D", 80.dp)
        HeaderCell("E", 160.dp)
        HeaderCell("F", 80.dp)
        HeaderCell("G", 120.dp)
        HeaderCell("H", 80.dp)
        HeaderCell("I", 120.dp)
        HeaderCell("J", 70.dp)
        HeaderCell("K", 70.dp)
        HeaderCell("L", 160.dp)
        HeaderCell("M", 160.dp)
        HeaderCell("N", 160.dp)
        HeaderCell("O", 100.dp)
    }
}

@Composable
private fun TableRow(r: PmsAutomation.PmsObj) {
    Row(Modifier.padding(vertical = 6.dp)) {
        BodyCell(r.A, 100.dp)
        BodyCell(r.B, 100.dp)
        BodyCell(r.C, 140.dp)
        BodyCell(r.D, 80.dp)
        BodyCell(r.E, 160.dp)
        BodyCell(r.F, 80.dp)
        BodyCell(r.G, 120.dp)
        BodyCell(r.H, 80.dp)
        BodyCell(r.I, 120.dp)
        BodyCell(r.J, 70.dp)
        BodyCell(r.K, 70.dp)
        BodyCell(r.L, 160.dp)
        BodyCell(r.M, 160.dp)
        BodyCell(r.N, 160.dp)
        BodyCell(r.O, 100.dp)
    }
}

@Composable
private fun HeaderCell(text: String, width: Dp) {
    Text(
        text = text,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun BodyCell(text: String, width: Dp) {
    Text(
        text = text,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1
    )
}
