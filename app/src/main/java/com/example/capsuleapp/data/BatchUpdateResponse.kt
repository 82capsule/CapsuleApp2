package com.example.capsuleapp.data

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class BatchUpdateResponse(
    val totalUpdatedRows: Int? = null,
    val totalUpdatedColumns: Int? = null,
    val totalUpdatedCells: Int? = null
)
