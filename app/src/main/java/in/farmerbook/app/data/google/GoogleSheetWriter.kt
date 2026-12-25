package `in`.farmerbook.app.data.google

import android.util.Log
import `in`.farmerbook.app.domain.GoogleSheetsParser
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.ParsedSheetData
import `in`.farmerbook.app.domain.SheetRowWriter
import `in`.farmerbook.app.domain.SheetSchema
import `in`.farmerbook.app.domain.SheetTabState
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

data class LiveSpreadsheetState(
    val biltiTab: SheetTabState,
    val lineTab: SheetTabState,
    val kharchaTab: SheetTabState?,
    val stockTab: SheetTabState?,
    val suchiTab: SheetTabState?,
    val badlavTab: SheetTabState?,
    val parsed: ParsedSheetData,
    val existingSuchiKeys: Set<String>,
)

sealed class SheetWriteOutcome {
    data object Success : SheetWriteOutcome()
    data object TokenExpired : SheetWriteOutcome()
    data object PermissionDenied : SheetWriteOutcome()
    data object MissingOrDeleted : SheetWriteOutcome()
    data class NetworkError(val reason: String) : SheetWriteOutcome()
}

sealed class LiveStateOutcome {
    data class Success(val state: LiveSpreadsheetState) : LiveStateOutcome()
    data object TokenExpired : LiveStateOutcome()
    data object PermissionDenied : LiveStateOutcome()
    data object MissingOrDeleted : LiveStateOutcome()
    data class NetworkError(val reason: String) : LiveStateOutcome()
}

sealed class PhotoUploadOutcome {
    data class Success(val fileId: String, val webViewLink: String) : PhotoUploadOutcome()
    data object TokenExpired : PhotoUploadOutcome()
    data object PermissionDenied : PhotoUploadOutcome()
    data class NetworkError(val reason: String) : PhotoUploadOutcome()
}

/**
 * Real Google Sheets v4 atomic writer & Drive v3 multipart photo uploader.
 * NEVER logs tokens, emails, names, or financial data.
 */
class GoogleSheetWriter(
    private val driveApi: GoogleDriveRestApi = GoogleApiClientFactory.driveApi,
    private val sheetsApi: GoogleSheetsRestApi = GoogleApiClientFactory.sheetsApi,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchLiveState(accessToken: String, spreadsheetId: String): LiveStateOutcome {
        val auth = "Bearer $accessToken"
        return try {
            val metaRes = sheetsApi.getSpreadsheetMetadata(auth, spreadsheetId)
            when (metaRes.code()) {
                401 -> return LiveStateOutcome.TokenExpired
                403 -> return LiveStateOutcome.PermissionDenied
                404 -> return LiveStateOutcome.MissingOrDeleted
            }
            if (!metaRes.isSuccessful) {
                return LiveStateOutcome.NetworkError("META_HTTP_${metaRes.code()}")
            }
            val metaRoot = JSONObject(metaRes.body()?.string().orEmpty())
            val sheetIdMap = mutableMapOf<String, Int>()
            val sheetsArr = metaRoot.optJSONArray("sheets") ?: JSONArray()
            for (i in 0 until sheetsArr.length()) {
                val props = sheetsArr.optJSONObject(i)?.optJSONObject("properties") ?: continue
                sheetIdMap[props.getString("title")] = props.getInt("sheetId")
            }

            val biltiSheetId = sheetIdMap[SheetSchema.TAB_BILTI]
                ?: return LiveStateOutcome.NetworkError("MISSING_BILTI_TAB")
            val lineSheetId = sheetIdMap[SheetSchema.TAB_BILTI_LINE]
                ?: return LiveStateOutcome.NetworkError("MISSING_LINE_TAB")

            val ranges = listOf(
                "'${SheetSchema.TAB_BILTI}'!A:Z",
                "'${SheetSchema.TAB_BILTI_LINE}'!A:Z",
                "'${SheetSchema.TAB_KHARCHA}'!A:Z",
                "'${SheetSchema.TAB_STOCK}'!A:Z",
                "'${SheetSchema.TAB_SUCHI}'!A:Z",
                "'${SheetSchema.TAB_BADLAV_LOG}'!A:Z",
            )
            val valRes = sheetsApi.batchGetValues(auth, spreadsheetId, ranges)
            when (valRes.code()) {
                401 -> return LiveStateOutcome.TokenExpired
                403 -> return LiveStateOutcome.PermissionDenied
                404 -> return LiveStateOutcome.MissingOrDeleted
            }
            if (!valRes.isSuccessful) {
                return LiveStateOutcome.NetworkError("VALUES_HTTP_${valRes.code()}")
            }

            val vr = JSONObject(valRes.body()?.string().orEmpty()).optJSONArray("valueRanges") ?: JSONArray()
            val biltiRows = extractMatrix(vr.optJSONObject(0))
            val lineRows = extractMatrix(vr.optJSONObject(1))
            val kharchaRows = extractMatrix(vr.optJSONObject(2))
            val stockRows = extractMatrix(vr.optJSONObject(3))
            val suchiRows = extractMatrix(vr.optJSONObject(4))
            val badlavRows = extractMatrix(vr.optJSONObject(5))

            val biltiTab = SheetRowWriter.parseTabState(biltiSheetId, biltiRows, "BiltiID")
            val lineTab = SheetRowWriter.parseTabState(lineSheetId, lineRows, "LineID")
            val kharchaTab = sheetIdMap[SheetSchema.TAB_KHARCHA]?.let {
                SheetRowWriter.parseTabState(it, kharchaRows, "ID")
            }
            val stockTab = sheetIdMap[SheetSchema.TAB_STOCK]?.let {
                SheetRowWriter.parseTabState(it, stockRows, "ID")
            }
            val suchiTab = sheetIdMap[SheetSchema.TAB_SUCHI]?.let {
                SheetRowWriter.parseTabState(it, suchiRows, "Naam")
            }
            val badlavTab = sheetIdMap[SheetSchema.TAB_BADLAV_LOG]?.let {
                SheetRowWriter.parseTabState(it, badlavRows, "ID")
            }

            val parsed = GoogleSheetsParser.parseAll(
                biltiRows = biltiRows,
                lineRows = lineRows,
                kharchaRows = kharchaRows,
                stockRows = stockRows,
                suchiRows = suchiRows,
            )

            val existingSuchiKeys = buildSet {
                parsed.parties.forEach { add("PARTY|${NameNormalizer.normalizeKey(it)}") }
                parsed.farms.forEach { add("FARM|${NameNormalizer.normalizeKey(it)}") }
                parsed.maals.forEach { add("MAAL|${NameNormalizer.normalizeKey(it)}") }
                parsed.bhags.forEach { add("BHAG|${NameNormalizer.normalizeKey(it)}") }
                parsed.varietiesByMaal.values.flatten().forEach { add("VARIETY|${NameNormalizer.normalizeKey(it)}") }
            }

            LiveStateOutcome.Success(
                LiveSpreadsheetState(
                    biltiTab = biltiTab,
                    lineTab = lineTab,
                    kharchaTab = kharchaTab,
                    stockTab = stockTab,
                    suchiTab = suchiTab,
                    badlavTab = badlavTab,
                    parsed = parsed,
                    existingSuchiKeys = existingSuchiKeys,
                )
            )
        } catch (_: IOException) {
            LiveStateOutcome.NetworkError("IO_ERROR")
        } catch (_: Exception) {
            Log.w(TAG, "Fetch live state unexpected error")
            LiveStateOutcome.NetworkError("PARSE_ERROR")
        }
    }

    suspend fun executeBatchUpdate(
        accessToken: String,
        spreadsheetId: String,
        batchJson: String,
    ): SheetWriteOutcome {
        val auth = "Bearer $accessToken"
        return try {
            val res = sheetsApi.batchUpdate(auth, spreadsheetId, batchJson.toRequestBody(jsonMediaType))
            when (res.code()) {
                401 -> SheetWriteOutcome.TokenExpired
                403 -> SheetWriteOutcome.PermissionDenied
                404 -> SheetWriteOutcome.MissingOrDeleted
                else -> if (res.isSuccessful) {
                    SheetWriteOutcome.Success
                } else {
                    Log.w(TAG, "Atomic batchUpdate failed: HTTP ${res.code()}")
                    SheetWriteOutcome.NetworkError("BATCH_HTTP_${res.code()}")
                }
            }
        } catch (_: IOException) {
            SheetWriteOutcome.NetworkError("IO_ERROR")
        } catch (_: Exception) {
            Log.w(TAG, "Atomic batchUpdate unexpected error")
            SheetWriteOutcome.NetworkError("UNKNOWN")
        }
    }

    /**
     * Uploads JPEG to `<Vyapar> - Photo/Bilti` folder.
     * Checks Drive first for `farmerbook_bilti_id` appProperty so timeout retries NEVER upload duplicate photos.
     */
    suspend fun uploadBiltiPhoto(
        accessToken: String,
        biltiFolderId: String,
        biltiId: String,
        file: File,
    ): PhotoUploadOutcome = uploadPhoto(
        accessToken = accessToken,
        folderId = biltiFolderId,
        propKey = "farmerbook_bilti_id",
        propType = "bilti_photo",
        fileNamePrefix = "bilti",
        entityId = biltiId,
        file = file,
    )

    suspend fun uploadBillPhoto(
        accessToken: String,
        billFolderId: String,
        kharchaId: String,
        file: File,
    ): PhotoUploadOutcome = uploadPhoto(
        accessToken = accessToken,
        folderId = billFolderId,
        propKey = "farmerbook_bill_id",
        propType = "bill_photo",
        fileNamePrefix = "bill",
        entityId = kharchaId,
        file = file,
    )

    private suspend fun uploadPhoto(
        accessToken: String,
        folderId: String,
        propKey: String,
        propType: String,
        fileNamePrefix: String,
        entityId: String,
        file: File,
    ): PhotoUploadOutcome {
        if (!file.exists()) return PhotoUploadOutcome.NetworkError("FILE_MISSING")
        val auth = "Bearer $accessToken"
        return try {
            val q = "trashed=false and appProperties has { key='$propKey' and value='$entityId' }"
            val existingRes = driveApi.listFiles(auth, q, fields = "files(id,name,webViewLink)")
            when (existingRes.code()) {
                401 -> return PhotoUploadOutcome.TokenExpired
                403 -> return PhotoUploadOutcome.PermissionDenied
            }
            if (existingRes.isSuccessful) {
                val files = JSONObject(existingRes.body()?.string().orEmpty()).optJSONArray("files")
                if (files != null && files.length() > 0) {
                    val f = files.getJSONObject(0)
                    val id = f.getString("id")
                    val link = f.optString("webViewLink").ifBlank {
                        "https://drive.google.com/file/d/$id/view"
                    }
                    return PhotoUploadOutcome.Success(id, link)
                }
            }

            val meta = JSONObject().apply {
                put("name", "${fileNamePrefix}_${entityId}.jpg")
                if (folderId.isNotBlank()) {
                    put("parents", JSONArray().put(folderId))
                }
                put("appProperties", JSONObject().apply {
                    put("farmerbook_type", propType)
                    put(propKey, entityId)
                })
            }.toString()

            val body = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(meta.toRequestBody(jsonMediaType))
                .addPart(file.asRequestBody("image/jpeg".toMediaType()))
                .build()

            val res = driveApi.uploadMultipartFile(auth, body = body)
            when (res.code()) {
                401 -> PhotoUploadOutcome.TokenExpired
                403 -> PhotoUploadOutcome.PermissionDenied
                else -> if (res.isSuccessful) {
                    val obj = JSONObject(res.body()?.string().orEmpty())
                    val id = obj.getString("id")
                    val link = obj.optString("webViewLink").ifBlank {
                        "https://drive.google.com/file/d/$id/view"
                    }
                    PhotoUploadOutcome.Success(id, link)
                } else {
                    Log.w(TAG, "Photo upload failed: HTTP ${res.code()}")
                    PhotoUploadOutcome.NetworkError("UPLOAD_HTTP_${res.code()}")
                }
            }
        } catch (_: IOException) {
            PhotoUploadOutcome.NetworkError("IO_ERROR")
        } catch (_: Exception) {
            Log.w(TAG, "Photo upload unexpected error")
            PhotoUploadOutcome.NetworkError("UNKNOWN")
        }
    }

    private fun extractMatrix(rangeObj: JSONObject?): List<List<Any?>> {
        val values = rangeObj?.optJSONArray("values") ?: return emptyList()
        return buildList {
            for (r in 0 until values.length()) {
                val rowArr = values.optJSONArray(r) ?: continue
                add(buildList {
                    for (c in 0 until rowArr.length()) {
                        add(if (rowArr.isNull(c)) null else rowArr.get(c))
                    }
                })
            }
        }
    }

    companion object {
        private const val TAG = "FarmerBookWriter"
    }
}
