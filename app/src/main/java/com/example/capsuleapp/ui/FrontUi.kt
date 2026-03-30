package com.example.capsuleapp.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.capsuleapp.model.ChatMessage
import com.example.capsuleapp.vm.ChatViewModel
import kotlinx.coroutines.delay

// ---- 색상 정의 ----
val TossBlue = Color(0xFF3182F6)
val TossGrey = Color(0xFFF2F4F6)
val TossText = Color(0xFF191F28)

// ---- 언어 설정 ----
enum class AppLanguage(val label: String) {
    KOREAN("한국어"), ENGLISH("English"), JAPANESE("日本語"), CHINESE("中文")
}

object Strings {
    var currentLang by mutableStateOf(AppLanguage.KOREAN)

    private val mapKo = mapOf(
        "help" to "무엇을 도와드릴까요?",
        "chat_btn" to "채팅 상담하기",
        "call_btn" to "전화로 문의하기",
        "start_chat" to "상담 시작하기",
        "start_call" to "전화 연결하기",
        "name" to "이름",
        "room" to "객실 번호",
        "unknown" to "객실 번호를 몰라요",
        "start" to "시작",
        "sending" to "전송",
        "input" to "메시지 입력",
        "edit" to "수정하기",
        "delete" to "삭제하기",
        "deleted" to "삭제된 메시지입니다",
        "admin_login" to "관리자 접속",
        "pwd" to "비밀번호",
        "check" to "확인",
        "cancel" to "취소"
    )

    private val mapEn = mapOf(
        "help" to "How can I help?",
        "chat_btn" to "Chat Support",
        "call_btn" to "Call Us",
        "start_chat" to "Start Chat",
        "start_call" to "Start Call",
        "name" to "Name",
        "room" to "Room No.",
        "unknown" to "I don't know",
        "start" to "Start",
        "sending" to "Send",
        "input" to "Type message",
        "edit" to "Edit",
        "delete" to "Delete",
        "deleted" to "Message deleted",
        "admin_login" to "Admin Login",
        "pwd" to "Password",
        "check" to "OK",
        "cancel" to "Cancel"
    )

    private val mapJa = mapOf(
        "help" to "どのようなご用件でしょうか？",
        "chat_btn" to "チャット相談",
        "call_btn" to "電話で問い合わせ",
        "start_chat" to "相談開始",
        "start_call" to "通話開始",
        "name" to "お名前",
        "room" to "部屋番号",
        "unknown" to "部屋番号が分かりません",
        "start" to "開始",
        "sending" to "送信",
        "input" to "メッセージを入力",
        "edit" to "編集",
        "delete" to "削除",
        "deleted" to "削除されたメッセージです",
        "admin_login" to "管理者ログイン",
        "pwd" to "パスワード",
        "check" to "確認",
        "cancel" to "キャンセル"
    )

    private val mapZh = mapOf(
        "help" to "有什么可以帮您？",
        "chat_btn" to "聊天咨询",
        "call_btn" to "电话咨询",
        "start_chat" to "开始咨询",
        "start_call" to "开始通话",
        "name" to "姓名",
        "room" to "房间号",
        "unknown" to "不知道房间号",
        "start" to "开始",
        "sending" to "发送",
        "input" to "输入信息",
        "edit" to "修改",
        "delete" to "删除",
        "deleted" to "已删除的消息",
        "admin_login" to "管理员登录",
        "pwd" to "密码",
        "check" to "确认",
        "cancel" to "取消"
    )

    fun get(key: String): String = when (currentLang) {
        AppLanguage.KOREAN -> mapKo[key] ?: key
        AppLanguage.ENGLISH -> mapEn[key] ?: key
        AppLanguage.JAPANESE -> mapJa[key] ?: key
        AppLanguage.CHINESE -> mapZh[key] ?: key
    }
}

@Composable
fun FrontUiRoot(onSwitchToAdmin: () -> Unit) {
    var screen by remember { mutableStateOf("HOME") }
    val chatVm: ChatViewModel = viewModel()

    Box(Modifier.fillMaxSize()) {
        when (screen) {
            "HOME" -> FrontHomeScreen(
                onChatClick = { screen = "CHAT_INPUT" },
                onCallClick = { screen = "CALL_INPUT" },
                onAdminClick = onSwitchToAdmin
            )

            "CHAT_INPUT" -> ChatInputScreen(
                isCall = false,
                onStart = { name, room ->
                    chatVm.startChat(name, room, isAdmin = false)
                    screen = "CHAT_ROOM"
                },
                onBack = { screen = "HOME" }
            )

            "CALL_INPUT" -> ChatInputScreen(
                isCall = true,
                onStart = { name, room ->
                    chatVm.startCall(name, room)
                    screen = "CALL_WAIT"
                },
                onBack = { screen = "HOME" }
            )

            "CALL_WAIT" -> CallWaitScreen(
                viewModel = chatVm,
                onConnected = { screen = "VOICE_CALL" },
                onFailed = {
                    chatVm.closeChat()
                    screen = "HOME"
                },
                onCancel = {
                    chatVm.closeChat()
                    screen = "HOME"
                }
            )

            "CHAT_ROOM" -> ChatRoomScreen(
                viewModel = chatVm,
                isUser = true,
                onClose = {
                    chatVm.closeChat()
                    screen = "HOME"
                }
            )

            "VOICE_CALL" -> PermissionCheckScreen(
                onGranted = {
                    VoiceCallScreen(
                        channelName = chatVm.currentSheetName ?: "FrontDesk",
                        onEndCall = {
                            chatVm.endCall()
                            screen = "HOME"
                        }
                    )
                },
                onDenied = { screen = "HOME" }
            )
        }

        LanguageSelector(Modifier.align(Alignment.TopStart).padding(16.dp))
    }
}

@Composable
fun PermissionCheckScreen(
    onGranted: @Composable () -> Unit,
    onDenied: () -> Unit
) {
    var hasPerm by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) hasPerm = true else onDenied()
    }

    LaunchedEffect(Unit) {
        launcher.launch(Manifest.permission.RECORD_AUDIO)
    }

    if (hasPerm) {
        onGranted()
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("마이크 권한이 필요합니다.")
        }
    }
}

@Composable
fun CallWaitScreen(
    viewModel: ChatViewModel,
    onConnected: () -> Unit,
    onFailed: () -> Unit,
    onCancel: () -> Unit
) {
    val state by viewModel.callRequestUi.collectAsState()

    LaunchedEffect(state) {
        when (state) {
            is ChatViewModel.CallRequestUiState.Success -> {
                onConnected()
                viewModel.resetCallRequestUi()
            }

            is ChatViewModel.CallRequestUiState.Busy,
            is ChatViewModel.CallRequestUiState.Error -> {
                delay(1400)
                onFailed()
                viewModel.resetCallRequestUi()
            }

            else -> Unit
        }
    }

    val message = when (val s = state) {
        is ChatViewModel.CallRequestUiState.Requesting -> "전화 연결 요청 중..."
        is ChatViewModel.CallRequestUiState.Success -> "연결 중..."
        is ChatViewModel.CallRequestUiState.Busy -> s.reason
        is ChatViewModel.CallRequestUiState.Error -> s.reason
        else -> "대기 중..."
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (state is ChatViewModel.CallRequestUiState.Requesting || state is ChatViewModel.CallRequestUiState.Success) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
            }
            Text(message, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TossText)
            Spacer(Modifier.height(24.dp))
            OutlinedButton(onClick = onCancel) { Text("취소") }
        }
    }
}

@Composable
fun LanguageSelector(modifier: Modifier) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier) {
        Button(
            onClick = { expanded = true },
            colors = ButtonDefaults.buttonColors(containerColor = Color.LightGray),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            modifier = Modifier.height(36.dp)
        ) {
            Text(Strings.currentLang.label, color = Color.Black, fontSize = 12.sp)
        }

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AppLanguage.entries.forEach { lang ->
                DropdownMenuItem(
                    text = { Text(lang.label) },
                    onClick = {
                        Strings.currentLang = lang
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun FrontHomeScreen(
    onChatClick: () -> Unit,
    onCallClick: () -> Unit,
    onAdminClick: () -> Unit
) {
    var showPasswordDialog by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(Strings.get("help"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TossText)

            Button(
                onClick = onChatClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TossGrey,
                    contentColor = TossBlue
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.size(width = 220.dp, height = 60.dp)
            ) {
                Text(Strings.get("chat_btn"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }

            Button(
                onClick = onCallClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TossGrey,
                    contentColor = TossText
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.size(width = 220.dp, height = 60.dp)
            ) {
                Text(Strings.get("call_btn"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        TextButton(
            onClick = { showPasswordDialog = true },
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
        ) {
            Text("Admin", color = Color.LightGray)
        }
    }

    if (showPasswordDialog) {
        AdminPasswordDialog(
            onDismiss = { showPasswordDialog = false },
            onSuccess = {
                showPasswordDialog = false
                onAdminClick()
            }
        )
    }
}

@Composable
fun AdminPasswordDialog(
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Strings.get("admin_login")) },
        text = {
            Column {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = false },
                    label = { Text(Strings.get("pwd")) },
                    singleLine = true,
                    isError = error
                )
                if (error) Text("Error", color = Color.Red, fontSize = 12.sp)
            }
        },
        confirmButton = {
            Button(onClick = {
                if (password == "1958") onSuccess() else error = true
            }) { Text(Strings.get("check")) }
        },
        dismissButton = {
            Button(onClick = onDismiss) { Text(Strings.get("cancel")) }
        }
    )
}

@Composable
fun ChatInputScreen(
    isCall: Boolean,
    onStart: (String, String) -> Unit,
    onBack: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var room by remember { mutableStateOf("") }
    var unknownRoom by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp)
            .background(Color.White)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
        }

        Text(
            if (isCall) Strings.get("start_call") else Strings.get("start_chat"),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 32.dp)
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(Strings.get("name")) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = if (unknownRoom) "Unknown" else room,
            onValueChange = { room = it },
            label = { Text(Strings.get("room")) },
            enabled = !unknownRoom,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = unknownRoom, onCheckedChange = { unknownRoom = it })
            Text(Strings.get("unknown"))
        }

        Spacer(Modifier.weight(1f))

        Button(
            onClick = { onStart(name, if (unknownRoom) "모름" else room) },
            enabled = name.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = TossBlue)
        ) {
            Text(Strings.get("start"), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomScreen(
    viewModel: ChatViewModel,
    isUser: Boolean,
    onClose: () -> Unit
) {
    val messages by viewModel.messages.collectAsState()
    val status by viewModel.sessionStatus.collectAsState()
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }

    var editingMsg by remember { mutableStateOf<ChatMessage?>(null) }
    var editTextInput by remember { mutableStateOf("") }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    LaunchedEffect(status) {
        if (status == "ENDED") {
            delay(10_000)
            onClose()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(if (isUser) Strings.get("chat_btn") else (viewModel.currentSheetName ?: "Chat"))
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { inner ->
        Column(
            Modifier
                .padding(inner)
                .fillMaxSize()
                .background(Color(0xFFF9FAFB))
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 16.dp)
            ) {
                items(messages) { msg ->
                    val isMe = if (isUser) msg.sender == "USER" else msg.sender == "ADMIN"

                    ChatBubbleWithMenu(
                        msg = msg,
                        isMe = isMe,
                        onEdit = {
                            editingMsg = msg
                            editTextInput = msg.message
                        },
                        onDelete = { viewModel.deleteMessage(msg) }
                    )
                }

                if (status == "ENDED") {
                    item {
                        Text(
                            "상담이 종료되었습니다.",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            color = Color.Gray,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            if (status == "ACTIVE") {
                Row(
                    Modifier
                        .padding(8.dp)
                        .background(Color.White, RoundedCornerShape(24.dp))
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(Strings.get("input")) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                    IconButton(onClick = {
                        if (inputText.isNotBlank()) {
                            viewModel.sendMessage(inputText, if (isUser) "USER" else "ADMIN")
                            inputText = ""
                        }
                    }) {
                        Icon(Icons.Default.Send, Strings.get("sending"), tint = TossBlue)
                    }
                }
            }
        }
    }

    if (editingMsg != null) {
        AlertDialog(
            onDismissRequest = { editingMsg = null },
            title = { Text(Strings.get("edit")) },
            text = {
                OutlinedTextField(
                    value = editTextInput,
                    onValueChange = { editTextInput = it }
                )
            },
            confirmButton = {
                Button(onClick = {
                    editingMsg?.let { viewModel.editMessage(it, editTextInput) }
                    editingMsg = null
                }) { Text(Strings.get("check")) }
            },
            dismissButton = {
                Button(onClick = { editingMsg = null }) { Text(Strings.get("cancel")) }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatBubbleWithMenu(
    msg: ChatMessage,
    isMe: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.align(if (isMe) Alignment.CenterEnd else Alignment.CenterStart),
            horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .background(
                        color = if (isMe) TossBlue else Color.White,
                        shape = RoundedCornerShape(
                            topStart = 18.dp,
                            topEnd = 18.dp,
                            bottomStart = if (isMe) 18.dp else 4.dp,
                            bottomEnd = if (isMe) 4.dp else 18.dp
                        )
                    )
                    .combinedClickable(
                        onClick = {},
                        onLongClick = {
                            if (
                                isMe &&
                                msg.message != Strings.get("deleted") &&
                                msg.message != "삭제된 메시지입니다"
                            ) {
                                showMenu = true
                            }
                        }
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = msg.message,
                    color = if (isMe) Color.White else TossText,
                    fontSize = 16.sp
                )
            }

            Text(msg.timestamp.takeLast(8), fontSize = 11.sp, color = Color.Gray)

            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(
                    text = { Text(Strings.get("edit")) },
                    onClick = { showMenu = false; onEdit() }
                )
                DropdownMenuItem(
                    text = { Text(Strings.get("delete")) },
                    onClick = { showMenu = false; onDelete() }
                )
            }
        }
    }
}
