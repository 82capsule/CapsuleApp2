package com.example.capsuleapp.data

object SheetsConfig {
    // ★ 네 프로젝트 시트 설정
    const val SPREADSHEET_ID = "1Qo1m-Sy-NWIbfW948e-bUH7BHSvcRv2jrjMq3nDhJA0"

    // ----- 메인/백업 -----
    const val SHEET_NAME     = "82Database"
    const val MAIN_RANGE     = "$SHEET_NAME!A2:O40"
    const val BACKUP_RANGE   = "$SHEET_NAME!A41:O500"

    // ----- ✅ 캘린더(82calender) -----
    // 실제 시트명이 '82calender'인 점 주의(철자 고정).
    const val CALENDAR_SHEET = "82calender"
    const val CALENDAR_RANGE = "$CALENDAR_SHEET!A2:O500"  // A~O(15열), 충분한 행 범위
}
