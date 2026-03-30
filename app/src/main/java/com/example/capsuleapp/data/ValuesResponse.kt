package com.example.capsuleapp.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ValuesResponse(
    @Json(name = "values")
    val values: List<List<String>>? = null
)
