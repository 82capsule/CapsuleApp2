package com.example.capsuleapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.capsuleapp.model.Row15
import com.example.capsuleapp.util.computeAvailableRooms

@Composable
fun RoomDetailScreen(
    row: Row15,
    usedRooms: Set<String>,
    onChangeRoom: (String) -> Unit,
    onChangeDates: (String, String) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("상세정보", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        DetailRow("ACCT#", row.B)
        DetailRow("예약번호", row.C)
        DetailRow("객실#", row.D.ifEmpty { "(미배정)" })
        DetailRow("객실타입", row.E)
        DetailRow("입실일", row.G)
        DetailRow("퇴실일", row.I)
        DetailRow("고객명", row.N.ifEmpty { row.L })
        DetailRow("상태", row.O)

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { showPicker = true }) { Text("객실 변경") }
            Button(onClick = { showDate = true }) { Text("날짜 변경") }
        }
    }

    /* ---- 객실 선택 다이얼로그 ---- */
    if (showPicker) {
        val avail = computeAvailableRooms(row.E, usedRooms)
        AlertDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = { /* 선택 즉시 반영 → 확인 버튼 불필요 */ },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("닫기") } },
            title = { Text("가용 객실 선택") },
            text = {
                Column {
                    if (avail.isEmpty()) {
                        Text("가용 객실이 없습니다.")
                    } else {
                        avail.forEach { code ->
                            Text(
                                text = code,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showPicker = false
                                        onChangeRoom(code)
                                    }
                                    .padding(8.dp)
                            )
                        }
                    }
                }
            }
        )
    }

    /* ---- 날짜 변경 다이얼로그 ---- */
    if (showDate) {
        var cin by remember { mutableStateOf(row.G) }
        var cout by remember { mutableStateOf(row.I) }
        AlertDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    showDate = false
                    onChangeDates(cin, cout)
                }) { Text("저장") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("취소") } },
            title = { Text("날짜 변경 (yyyy-mm-dd)") },
            text = {
                Column {
                    OutlinedTextField(value = cin, onValueChange = { cin = it }, label = { Text("체크인") })
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = cout, onValueChange = { cout = it }, label = { Text("체크아웃") })
                }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontWeight = FontWeight.SemiBold)
        Text(value)
    }
}
