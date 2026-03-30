package com.example.capsuleapp.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capsuleapp.util.VoiceManager

@Composable
fun VoiceCallScreen(
    channelName: String, // UI상 표시용으로만 사용
    onEndCall: () -> Unit
) {
    val context = LocalContext.current
    val actualChannel = remember { "FrontDesk" } // ✅ 실제 Agora 채널은 1개로 고정

    var statusText by remember { mutableStateOf("채널 접속 준비...") }
    var isConnected by remember { mutableStateOf(false) }

    var joinRet by remember { mutableStateOf<Int?>(null) }
    var localUid by remember { mutableStateOf<Int?>(null) }
    var remoteUid by remember { mutableStateOf<Int?>(null) }
    var lastError by remember { mutableStateOf<Int?>(null) }
    var connState by remember { mutableStateOf<Int?>(null) }
    var connReason by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(Unit) {
        // 1) 콜백 먼저 연결 (join 전에 붙여야 로그/상태를 놓치지 않음)
        VoiceManager.onJoinChannelSuccess = { ch, uid ->
            localUid = uid
            statusText = "채널 입장 완료: $ch (uid=$uid)"
            Log.i("VoiceCallScreen", "JOIN_OK channel=$ch uid=$uid")
        }
        VoiceManager.onUserJoined = { uid ->
            remoteUid = uid
            statusText = "상대 연결됨 (uid=$uid)"
            isConnected = true
            Log.i("VoiceCallScreen", "REMOTE_JOIN uid=$uid")
        }
        VoiceManager.onUserOffline = { uid ->
            statusText = "상대 나감 (uid=$uid)"
            isConnected = false
            remoteUid = null
            Log.i("VoiceCallScreen", "REMOTE_LEFT uid=$uid")
        }
        VoiceManager.onError = { err ->
            lastError = err
            statusText = "Agora 에러 발생 (code=$err)"
            isConnected = false
            Log.e("VoiceCallScreen", "AGORA_ERROR code=$err")
        }
        VoiceManager.onConnectionStateChanged = { state, reason ->
            connState = state
            connReason = reason
        }

        // 2) 엔진 init + join
        VoiceManager.init(context)
        VoiceManager.setSpeakerphone(true)
        statusText = "채널 접속 중... ($actualChannel)"
        joinRet = VoiceManager.joinChannel(actualChannel)

        onDispose {
            VoiceManager.leaveChannel()
            VoiceManager.clearCallbacks()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF202124)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(120.dp).background(Color.Gray, CircleShape),
            Alignment.Center
        ) {
            Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(80.dp))
        }
        Spacer(Modifier.height(32.dp))
        Text(
            if (isConnected) "통화 중" else "연결 중...",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(16.dp))
        Text(statusText, color = Color.LightGray, fontSize = 16.sp)

        Spacer(Modifier.height(18.dp))
        // ✅ 디버그 정보 (Logcat 없이도 상태를 볼 수 있게)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("표시용 방: $channelName", color = Color.Gray, fontSize = 12.sp)
            Text("실제 채널: $actualChannel", color = Color.Gray, fontSize = 12.sp)
            Text("join ret: ${joinRet ?: "-"}", color = Color.Gray, fontSize = 12.sp)
            Text("local uid: ${localUid ?: "-"}", color = Color.Gray, fontSize = 12.sp)
            Text("remote uid: ${remoteUid ?: "-"}", color = Color.Gray, fontSize = 12.sp)
            Text(
                "conn: state=${connState ?: "-"} reason=${connReason ?: "-"}",
                color = Color.Gray,
                fontSize = 12.sp
            )
            if (lastError != null) {
                Text("error: $lastError", color = Color.Red, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(64.dp))
        Button(
            onClick = onEndCall,
            colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
            shape = CircleShape,
            modifier = Modifier.size(72.dp),
            contentPadding = PaddingValues(0.dp)
        ) {
            Icon(Icons.Default.CallEnd, "끊기", tint = Color.White, modifier = Modifier.size(32.dp))
        }
    }
}
