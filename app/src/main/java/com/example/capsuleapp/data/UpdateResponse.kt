package com.example.capsuleapp.data

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class UpdateResponse(
    val updatedRange: String? = null,
    val updatedRows: Int? = null,
    val updatedColumns: Int? = null,
    val updatedCells: Int? = null
)
