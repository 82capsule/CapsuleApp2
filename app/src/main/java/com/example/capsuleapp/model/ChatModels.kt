package com.example.capsuleapp.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ChatMessage(
    val sheetName: String,
    val sender: String,    // "ADMIN" or "USER"
    val message: String,
    val timestamp: String, // yyyy-MM-dd HH:mm:ss
    val rowIndex: Int = -1 // ✅ [신규] 수정/삭제를 위해 행 번호 저장 (몇 번째 줄인지)
)

// ✅ [신규] 채팅방 목록용 데이터 모델
data class ChatRoomInfo(
    val sheetName: String,
    val lastMessage: String,
    val unreadCount: Int,
    val lastUpdated: String
)