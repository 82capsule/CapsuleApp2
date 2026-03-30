package com.example.capsuleapp.data

import com.squareup.moshi.JsonClass

// 시트 추가/삭제 등 구조 변경용 요청 래퍼
@JsonClass(generateAdapter = true)
data class SheetBatchRequest(
    val requests: List<SheetRequestItem>
)

@JsonClass(generateAdapter = true)
data class SheetRequestItem(
    val addSheet: AddSheetProps? = null
)

@JsonClass(generateAdapter = true)
data class AddSheetProps(
    val properties: SheetProperties
)

@JsonClass(generateAdapter = true)
data class SheetProperties(
    val title: String // 시트 이름 (예: "홍길동_101")
)