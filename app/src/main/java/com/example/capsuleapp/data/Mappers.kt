package com.example.capsuleapp.data

import com.example.capsuleapp.model.Row15

fun ValuesResponse.toRow15List(skipHeader: Boolean = true): List<Row15> {
    val rows = values.orEmpty()
    val body = if (skipHeader && rows.isNotEmpty()) rows.drop(1) else rows
    return body.map { r ->
        Row15(
            A = r.getOrNull(0) ?: "",  B = r.getOrNull(1) ?: "",  C = r.getOrNull(2) ?: "",
            D = r.getOrNull(3) ?: "",  E = r.getOrNull(4) ?: "",  F = r.getOrNull(5) ?: "",
            G = r.getOrNull(6) ?: "",  H = r.getOrNull(7) ?: "",  I = r.getOrNull(8) ?: "",
            J = r.getOrNull(9) ?: "",  K = r.getOrNull(10) ?: "", L = r.getOrNull(11) ?: "",
            M = r.getOrNull(12) ?: "", N = r.getOrNull(13) ?: "", O = r.getOrNull(14) ?: ""
        )
    }
}
