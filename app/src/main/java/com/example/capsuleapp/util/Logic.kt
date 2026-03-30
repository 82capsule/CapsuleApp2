package com.example.capsuleapp.util

/**
 * 객실 타입(E열)에 따라 선택 가능한 객실 코드 풀을 만들고,
 * 이미 사용 중(메인+백업)인 코드(usedRooms)를 제외해 반환.
 *
 * 규칙:
 *  - "MEN Domitory"      → E1 ~ E10
 *  - "MEN Domitory 08"   → E11 ~ E18
 *  - "WOMEN Domitory"    → T1 ~ T10
 *  - "WOMEN Domitory 10" → T11 ~ T20
 */
fun computeAvailableRooms(roomType: String, usedRooms: Set<String>): List<String> {
    val pool: List<String> = when (roomType.trim()) {
        "MEN Domitory"       -> (1..10).map { "E$it" }
        "MEN Domitory 08"    -> (11..18).map { "E$it" }
        "WOMEN Domitory"     -> (1..10).map { "T$it" }
        "WOMEN Domitory 10"  -> (11..20).map { "T$it" }
        else -> emptyList()
    }
    return pool.filter { it !in usedRooms }
}