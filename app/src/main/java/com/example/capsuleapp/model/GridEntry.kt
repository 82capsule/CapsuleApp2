package com.example.capsuleapp.model

/** 섹션 헤더 + 아이템(행 인덱스)로 그리드를 구성하기 위한 모델 */
sealed class GridEntry {
    data class Header(val title: String) : GridEntry()
    /** rows 리스트(표시용)에 대한 인덱스 */
    data class Item(val index: Int) : GridEntry()
}
