package com.example.capsuleapp.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capsuleapp.vm.ChatViewModel

@Composable
fun AdminChatListScreen(
    viewModel: ChatViewModel,
    onOpenChat: (String) -> Unit,
    onJoinCall: () -> Unit
) {
    val rooms by viewModel.chatRooms.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) onJoinCall()
    }

    LaunchedEffect(Unit) {
        viewModel.loadChatRooms()
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "채팅 상담 관리",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Default.Call, "Call", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("전화 받기")
                }

                Spacer(Modifier.width(8.dp))

                IconButton(onClick = { viewModel.loadChatRooms() }) {
                    Icon(Icons.Default.Refresh, "새로고침")
                }
            }
        }

        if (rooms.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("진행 중인 상담이 없습니다.", color = Color.Gray)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(rooms) { room ->
                    val isCallRequest = room.lastMessage.contains("::REQ_CALL::")
                    val cardColor = if (isCallRequest) Color(0xFFE3F2FD) else Color.White

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenChat(room.sheetName) },
                        elevation = CardDefaults.cardElevation(2.dp),
                        colors = CardDefaults.cardColors(containerColor = cardColor)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    room.sheetName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (isCallRequest) "📞 전화 요청" else room.lastMessage.ifBlank { "(메시지 없음)" },
                                    maxLines = 1,
                                    color = if (isCallRequest) Color.Blue else Color.DarkGray,
                                    fontWeight = if (isCallRequest) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(room.lastUpdated, fontSize = 12.sp, color = Color.LightGray)
                            }

                            if (room.unreadCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .background(Color.Red, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = room.unreadCount.toString(),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
