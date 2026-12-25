package `in`.farmerbook.app.data.google

import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface GoogleDriveRestApi {
    @GET("drive/v3/files")
    suspend fun listFiles(
        @Header("Authorization") authHeader: String,
        @Query("q") query: String,
        @Query("fields") fields: String = "files(id,name,mimeType,trashed,appProperties,modifiedTime)",
        @Query("spaces") spaces: String = "drive",
        @Query("pageSize") pageSize: Int = 50,
    ): Response<ResponseBody>

    @GET("drive/v3/files/{fileId}")
    suspend fun getFile(
        @Header("Authorization") authHeader: String,
        @Path("fileId") fileId: String,
        @Query("fields") fields: String = "id,name,mimeType,trashed,appProperties",
    ): Response<ResponseBody>

    @POST("drive/v3/files")
    suspend fun createFile(
        @Header("Authorization") authHeader: String,
        @Query("fields") fields: String = "id,name,appProperties",
        @Body body: RequestBody,
    ): Response<ResponseBody>

    @PATCH("drive/v3/files/{fileId}")
    suspend fun updateFileMetadata(
        @Header("Authorization") authHeader: String,
        @Path("fileId") fileId: String,
        @Query("fields") fields: String = "id,name,appProperties",
        @Body body: RequestBody,
    ): Response<ResponseBody>

    @POST("upload/drive/v3/files")
    suspend fun uploadMultipartFile(
        @Header("Authorization") authHeader: String,
        @Query("uploadType") uploadType: String = "multipart",
        @Query("fields") fields: String = "id,name,webViewLink,appProperties",
        @Body body: RequestBody,
    ): Response<ResponseBody>

    @POST("drive/v3/files/{fileId}/copy")
    suspend fun copyFile(
        @Header("Authorization") authHeader: String,
        @Path("fileId") fileId: String,
        @Query("fields") fields: String = "id,name,webViewLink",
        @Body body: RequestBody,
    ): Response<ResponseBody>
}

interface GoogleSheetsRestApi {
    @POST("v4/spreadsheets")
    suspend fun createSpreadsheet(
        @Header("Authorization") authHeader: String,
        @Body body: RequestBody,
    ): Response<ResponseBody>

    @GET("v4/spreadsheets/{spreadsheetId}")
    suspend fun getSpreadsheetMetadata(
        @Header("Authorization") authHeader: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Query("fields") fields: String = "sheets(properties(sheetId,title))",
    ): Response<ResponseBody>

    @POST("v4/spreadsheets/{spreadsheetId}:batchUpdate")
    suspend fun batchUpdate(
        @Header("Authorization") authHeader: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Body body: RequestBody,
    ): Response<ResponseBody>

    @GET("v4/spreadsheets/{spreadsheetId}/values:batchGet")
    suspend fun batchGetValues(
        @Header("Authorization") authHeader: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Query("ranges") ranges: List<String>,
        @Query("valueRenderOption") valueRenderOption: String = "UNFORMATTED_VALUE",
        @Query("dateTimeRenderOption") dateTimeRenderOption: String = "SERIAL_NUMBER",
    ): Response<ResponseBody>
}

object GoogleApiClientFactory {
    // Zero HTTP body/header logging — prevents leaking OAuth tokens, emails, or financial data!
    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val driveApi: GoogleDriveRestApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://www.googleapis.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(GoogleDriveRestApi::class.java)
    }

    val sheetsApi: GoogleSheetsRestApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://sheets.googleapis.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(GoogleSheetsRestApi::class.java)
    }
}
