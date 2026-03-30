package com.example.capsuleapp.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import com.squareup.moshi.Moshi

// 👇 [신규 추가] 시트 목록(탭) 정보를 받기 위한 데이터 클래스들
@JsonClass(generateAdapter = true)
data class Spreadsheet(
    val sheets: List<Sheet>?
)

@JsonClass(generateAdapter = true)
data class Sheet(
    val properties: SheetProperties
)

// (SheetProperties는 SheetOperations.kt에 이미 정의되어 있다면 중복 에러가 날 수 있습니다.
// 만약 에러가 나면 이 클래스는 지워주세요. 없다면 그대로 두세요.)
/*
@JsonClass(generateAdapter = true)
data class SheetProperties(
    val title: String,
    val sheetId: Int? = null
)
*/

interface SheetsApi {
    // 1. 읽기 (GET values)
    @GET("v4/spreadsheets/{id}/values/{rangeA1}")
    suspend fun getValues(
        @Path("id") spreadsheetId: String,
        @Path("rangeA1") rangeA1: String,
        @Header("Authorization") bearer: String,
        @Query("valueRenderOption") valueRender: String = "UNFORMATTED_VALUE"
    ): ValuesResponse

    // 2. 수정하기 (PUT single range)
    @PUT("v4/spreadsheets/{id}/values/{rangeA1}")
    suspend fun updateValues(
        @Path("id") spreadsheetId: String,
        @Path("rangeA1") rangeA1: String,
        @Header("Authorization") bearer: String,
        @Query("valueInputOption") input: String = "RAW",
        @Body body: ValueRange
    ): UpdateResponse

    // 3. 일괄 수정하기 (POST batchUpdate - 값 중심)
    @POST("v4/spreadsheets/{id}/values:batchUpdate")
    suspend fun batchUpdate(
        @Path("id") spreadsheetId: String,
        @Header("Authorization") bearer: String,
        @Body body: BatchUpdateRequest
    ): BatchUpdateResponse

    // 4. 데이터 추가하기 (POST append)
    @POST("v4/spreadsheets/{id}/values/{rangeA1}:append")
    suspend fun appendValues(
        @Path("id") spreadsheetId: String,
        @Path("rangeA1") rangeA1: String,
        @Header("Authorization") bearer: String,
        @Query("valueInputOption") input: String = "RAW",
        @Body body: ValueRange
    ): AppendResponse

    // 5. 시트 구조 변경하기 (시트 추가/삭제 등)
    @POST("v4/spreadsheets/{id}:batchUpdate")
    suspend fun sheetOperations(
        @Path("id") spreadsheetId: String,
        @Header("Authorization") bearer: String,
        @Body body: SheetBatchRequest
    ): BatchUpdateResponse

    // 👇 [신규 추가] 시트 전체 메타데이터(탭 목록) 가져오기
    @GET("v4/spreadsheets/{id}")
    suspend fun getSpreadsheet(
        @Path("id") spreadsheetId: String,
        @Header("Authorization") bearer: String,
        @Query("fields") fields: String = "sheets.properties" // 필요한 필드만 요청
    ): Spreadsheet
}

object SheetsClient {
    val api: SheetsApi by lazy {
        val log = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }
        val http = OkHttpClient.Builder()
            .addInterceptor(log)
            .build()

        val moshi = Moshi.Builder().build()

        Retrofit.Builder()
            .baseUrl("https://sheets.googleapis.com/")
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .client(http)
            .build()
            .create(SheetsApi::class.java)
    }
}