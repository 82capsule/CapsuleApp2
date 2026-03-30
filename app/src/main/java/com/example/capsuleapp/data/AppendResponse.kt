package com.example.capsuleapp.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AppendResponse(
    @Json(name="updates") val updates: Updates?
)

@JsonClass(generateAdapter = true)
data class Updates(
    @Json(name="updatedRange") val updatedRange: String?,
    @Json(name="updatedRows") val updatedRows: Int?,
    @Json(name="updatedColumns") val updatedColumns: Int?,
    @Json(name="updatedCells") val updatedCells: Int?
)