package com.example.capsuleapp.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.capsuleapp.data.ChatRepository
import com.example.capsuleapp.model.ChatMessage
import com.example.capsuleapp.model.ChatRoomInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ChatViewModel : ViewModel() {
    private val repo = ChatRepository()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages = _messages.asStateFlow()

    private val _sessionStatus = MutableStateFlow("ACTIVE")
    val sessionStatus = _sessionStatus.asStateFlow()

    private val _chatRooms = MutableStateFlow<List<ChatRoomInfo>>(emptyList())
    val chatRooms = _chatRooms.asStateFlow()

    // ✅ 프론트 전화 요청 결과를 UI에서 확실히 처리하기 위한 상태
    sealed class CallRequestUiState {
        data object Idle : CallRequestUiState()
        data object Requesting : CallRequestUiState()
        data class Success(val rowIndex: Int) : CallRequestUiState()
        data class Busy(val reason: String = "상담 중입니다. 잠시 후 다시 시도해주세요.") : CallRequestUiState()
        data class Error(val reason: String = "전화 요청에 실패했습니다. 네트워크를 확인해주세요.") : CallRequestUiState()
    }

    private val _callRequestUi = MutableStateFlow<CallRequestUiState>(CallRequestUiState.Idle)
    val callRequestUi = _callRequestUi.asStateFlow()

    var currentSheetName: String? = null
    private var pollingJob: Job? = null
    var currentCallRowIndex: Int = -1

    fun loadChatRooms() {
        viewModelScope.launch { _chatRooms.value = repo.getChatRoomsWithUnread() }
    }

    private fun makeSheetName(name: String, room: String): String {
        return if (name.contains("_")) name else {
            val safeName = name.replace(" ", "")
            val safeRoom = room.replace(" ", "")
            "${safeName}_${safeRoom}"
        }
    }

    fun startChat(name: String, room: String, isAdmin: Boolean) {
        val sheetName = makeSheetName(name, room)
        currentSheetName = sheetName
        _sessionStatus.value = "ACTIVE"
        _messages.value = emptyList()
        _callRequestUi.value = CallRequestUiState.Idle

        viewModelScope.launch {
            if (!isAdmin) repo.createSheet(sheetName) else repo.updateLastReadTime(sheetName)
            startPolling(sheetName)
        }
    }

    // ✅ 프론트 "전화로 문의하기" 전용
    fun startCall(name: String, room: String) {
        val sheetName = makeSheetName(name, room)
        currentSheetName = sheetName
        _sessionStatus.value = "ACTIVE"
        _messages.value = emptyList()
        _callRequestUi.value = CallRequestUiState.Requesting

        viewModelScope.launch {
            repo.createSheet(sheetName)
            startPolling(sheetName)

            val row = repo.requestCall(sheetName)
            when {
                row >= 2 -> {
                    currentCallRowIndex = row
                    _callRequestUi.value = CallRequestUiState.Success(row)
                }
                row == -2 -> _callRequestUi.value = CallRequestUiState.Busy()
                else -> _callRequestUi.value = CallRequestUiState.Error()
            }
        }
    }

    fun resetCallRequestUi() {
        _callRequestUi.value = CallRequestUiState.Idle
    }

    fun acceptCall(sheetName: String, rowIndex: Int) {
        viewModelScope.launch {
            repo.acceptCall(sheetName, rowIndex)
            currentCallRowIndex = rowIndex
        }
    }

    fun endCall() {
        val sheet = currentSheetName ?: return
        val row = currentCallRowIndex
        if (row != -1) {
            viewModelScope.launch {
                repo.endCall(sheet, row)
                currentCallRowIndex = -1
                _callRequestUi.value = CallRequestUiState.Idle
            }
        }
    }

    private fun startPolling(sheetName: String) {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            repo.pollMessages(sheetName).collectLatest { msgs ->
                _messages.value = msgs
                if (msgs.any { it.message == "상담종료" }) _sessionStatus.value = "ENDED"
            }
        }
    }

    fun sendMessage(text: String, sender: String) {
        val sheet = currentSheetName ?: return
        if (text.isBlank()) return
        viewModelScope.launch {
            val tempMsg = ChatMessage(sheet, sender, text, "전송중...", -1)
            _messages.value = _messages.value + tempMsg
            repo.sendMessage(sheet, sender, text)
        }
    }

    fun editMessage(msg: ChatMessage, newText: String) {
        if (msg.rowIndex == -1) return
        viewModelScope.launch { repo.updateMessage(msg.sheetName, msg.rowIndex, msg.sender, msg.message, newText) }
    }

    fun deleteMessage(msg: ChatMessage) {
        if (msg.rowIndex == -1) return
        viewModelScope.launch { repo.updateMessage(msg.sheetName, msg.rowIndex, msg.sender, msg.message, "삭제된 메시지입니다.") }
    }

    fun closeChat() {
        pollingJob?.cancel()
        _messages.value = emptyList()
        currentSheetName = null
        _callRequestUi.value = CallRequestUiState.Idle
        loadChatRooms()
    }
}
