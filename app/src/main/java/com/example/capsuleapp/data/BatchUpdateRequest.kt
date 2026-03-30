package com.example.capsuleapp.data

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class BatchUpdateRequest(
    val valueInputOption: String = "RAW",
    val data: List<ValueRange>
)

@JsonClass(generateAdapter = true)
data class ValueRange(
    val range: String,
    val values: List<List<String>>
)
