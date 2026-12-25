package `in`.farmerbook.app.data.google

import android.util.Log
import `in`.farmerbook.app.domain.GoogleSheetsParser
import `in`.farmerbook.app.domain.ParsedSheetData
import `in`.farmerbook.app.domain.SheetSchema
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

data class DriveSheetCandidate(
    val fileId: String,
    val name: String,
    val trashed: Boolean,
    val modifiedTime: String = "",
    val setupId: String = "",
    val farmerBookType: String = "",
)

data class CreatedDriveSetup(
    val spreadsheetId: String,
    val spreadsheetName: String,
    val photoFolderId: String,
    val biltiFolderId: String,
    val billFolderId: String,
)

sealed class DriveDiscoveryResult {
    data class SingleActive(val sheet: DriveSheetCandidate) : DriveDiscoveryResult()
    data class MultipleActive(val sheets: List<DriveSheetCandidate>) : DriveDiscoveryResult()
    data class OnlyTrashed(val sheet: DriveSheetCandidate) : DriveDiscoveryResult()
    data object NoneFound : DriveDiscoveryResult()
    data object TokenExpired : DriveDiscoveryResult()
    data object PermissionDenied : DriveDiscoveryResult()
    data object NetworkError : DriveDiscoveryResult()
}

sealed class SheetCreateResult {
    data class Success(val setup: CreatedDriveSetup) : SheetCreateResult()
    data class MultipleSheetsFound(val sheets: List<DriveSheetCandidate>) : SheetCreateResult()
    data class TrashedSheetExists(val sheet: DriveSheetCandidate) : SheetCreateResult()
    data object AlreadyInProgress : SheetCreateResult()
    data object TokenExpired : SheetCreateResult()
    data object PermissionDenied : SheetCreateResult()
    data object NetworkError : SheetCreateResult()
}

sealed class SheetReadResult {
    data class Success(val data: ParsedSheetData, val sheetName: String) : SheetReadResult()
    data class Trashed(val sheetName: String) : SheetReadResult()
    data object BackupFileNotAllowed : SheetReadResult()
    data object MissingOrDeleted : SheetReadResult()
    data object TokenExpired : SheetReadResult()
    data object PermissionDenied : SheetReadResult()
    data object NetworkError : SheetReadResult()
}

sealed class SheetBackupResult {
    data class Success(val fileId: String, val name: String, val webViewLink: String = "") : SheetBackupResult()
    data object TokenExpired : SheetBackupResult()
    data object PermissionDenied : SheetBackupResult()
    data object NetworkError : SheetBackupResult()
}

/**
 * Real Drive API v3 + Sheets API v4 service (Phase 3: discovery, safe creation, and read-only loading).
 * - Uses ONLY https://www.googleapis.com/auth/drive.file scope.
 * - Uses Mutex + setupId appProperty re-check so double-taps or network drops NEVER create duplicate Sheets.
 * - NEVER logs tokens, emails, names, or financial data.
 */
class GoogleSheetService(
    private val driveApi: GoogleDriveRestApi = GoogleApiClientFactory.driveApi,
    private val sheetsApi: GoogleSheetsRestApi = GoogleApiClientFactory.sheetsApi,
) {
    private val createMutex = Mutex()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun discoverSheets(accessToken: String): DriveDiscoveryResult {
        val auth = "Bearer $accessToken"
        val query = "mimeType='application/vnd.google-apps.spreadsheet' and " +
            "appProperties has { key='${SheetSchema.PROP_TYPE}' and value='${SheetSchema.PROP_TYPE_SHEET}' }"

        return try {
            val response = driveApi.listFiles(auth, query)
            when (response.code()) {
                401 -> return DriveDiscoveryResult.TokenExpired
                403 -> return DriveDiscoveryResult.PermissionDenied
            }
            if (!response.isSuccessful) {
                Log.w(TAG, "Drive list failed: HTTP ${response.code()}")
                return DriveDiscoveryResult.NetworkError
            }
            val bodyStr = response.body()?.string().orEmpty()
            val files = parseCandidates(bodyStr)
                // Strictly ignore any file tagged as BACKUP (never treat backup copy as real Sheet)
                .filter { !it.farmerBookType.equals(SheetSchema.PROP_TYPE_BACKUP, ignoreCase = true) }
            val active = files.filter { !it.trashed }
            val trashed = files.filter { it.trashed }

            when {
                active.size == 1 -> DriveDiscoveryResult.SingleActive(active.first())
                active.size > 1 -> DriveDiscoveryResult.MultipleActive(active)
                trashed.isNotEmpty() -> DriveDiscoveryResult.OnlyTrashed(trashed.first())
                else -> DriveDiscoveryResult.NoneFound
            }
        } catch (_: IOException) {
            DriveDiscoveryResult.NetworkError
        } catch (_: Exception) {
            Log.w(TAG, "Drive list unexpected error")
            DriveDiscoveryResult.NetworkError
        }
    }

    /**
     * Guarded creation: re-checks Drive for an existing setupId/sheet first so double-tap or
     * post-timeout retry NEVER creates a duplicate Sheet.
     */
    suspend fun createSheetAndFolders(
        accessToken: String,
        businessName: String,
        setupId: String = UUID.randomUUID().toString(),
        allowCreateWhenTrashed: Boolean = false,
    ): SheetCreateResult {
        if (!createMutex.tryLock()) return SheetCreateResult.AlreadyInProgress
        try {
            val auth = "Bearer $accessToken"
            val cleanBusiness = businessName.trim().ifBlank { "FarmerBook" }

            // Re-check Drive first (prevents duplicate after network drop or double tap)
            when (val existing = discoverSheets(accessToken)) {
                is DriveDiscoveryResult.SingleActive -> {
                    val folders = ensurePhotoFolders(auth, cleanBusiness, setupId)
                    return SheetCreateResult.Success(
                        CreatedDriveSetup(
                            spreadsheetId = existing.sheet.fileId,
                            spreadsheetName = existing.sheet.name,
                            photoFolderId = folders.first,
                            biltiFolderId = folders.second,
                            billFolderId = folders.third,
                        )
                    )
                }
                is DriveDiscoveryResult.MultipleActive -> {
                    val matching = existing.sheets.firstOrNull { it.setupId == setupId && setupId.isNotBlank() }
                    return if (matching != null) {
                        val folders = ensurePhotoFolders(auth, cleanBusiness, setupId)
                        SheetCreateResult.Success(
                            CreatedDriveSetup(
                                spreadsheetId = matching.fileId,
                                spreadsheetName = matching.name,
                                photoFolderId = folders.first,
                                biltiFolderId = folders.second,
                                billFolderId = folders.third,
                            )
                        )
                    } else {
                        SheetCreateResult.MultipleSheetsFound(existing.sheets)
                    }
                }
                is DriveDiscoveryResult.OnlyTrashed -> {
                    if (!allowCreateWhenTrashed) {
                        return SheetCreateResult.TrashedSheetExists(existing.sheet)
                    }
                }
                DriveDiscoveryResult.TokenExpired -> return SheetCreateResult.TokenExpired
                DriveDiscoveryResult.PermissionDenied -> return SheetCreateResult.PermissionDenied
                DriveDiscoveryResult.NetworkError -> return SheetCreateResult.NetworkError
                DriveDiscoveryResult.NoneFound -> Unit
            }

            // 1. Create spreadsheet with exact Section 3 tabs, en_IN locale, Asia/Kolkata timezone
            val sheetTitle = "$cleanBusiness - Hisaab"
            val createBody = buildCreateSpreadsheetJson(sheetTitle)
            val createRes = sheetsApi.createSpreadsheet(auth, createBody.toRequestBody(jsonMediaType))
            when (createRes.code()) {
                401 -> return SheetCreateResult.TokenExpired
                403 -> return SheetCreateResult.PermissionDenied
            }
            if (!createRes.isSuccessful) {
                Log.w(TAG, "Sheet create failed: HTTP ${createRes.code()}")
                return SheetCreateResult.NetworkError
            }
            val createdObj = JSONObject(createRes.body()?.string().orEmpty())
            val spreadsheetId = createdObj.getString("spreadsheetId")
            val sheetIdByTitle = extractSheetIds(createdObj)

            // 2. Tag spreadsheet in Drive appProperties so app always recognizes it later
            val propBody = JSONObject().apply {
                put("appProperties", JSONObject().apply {
                    put(SheetSchema.PROP_TYPE, SheetSchema.PROP_TYPE_SHEET)
                    put(SheetSchema.PROP_SETUP_ID, setupId)
                })
            }.toString()
            val propRes = driveApi.updateFileMetadata(auth, spreadsheetId, body = propBody.toRequestBody(jsonMediaType))
            when (propRes.code()) {
                401 -> return SheetCreateResult.TokenExpired
                403 -> return SheetCreateResult.PermissionDenied
            }

            // 3. Populate headers (bold, frozen row 1) + initial Settings + initial Suchi as literal stringValue
            val batchBody = buildInitializeSheetsBatchJson(sheetIdByTitle, cleanBusiness)
            val batchRes = sheetsApi.batchUpdate(auth, spreadsheetId, batchBody.toRequestBody(jsonMediaType))
            when (batchRes.code()) {
                401 -> return SheetCreateResult.TokenExpired
                403 -> return SheetCreateResult.PermissionDenied
            }
            if (!batchRes.isSuccessful) {
                Log.w(TAG, "Sheet init batchUpdate failed: HTTP ${batchRes.code()}")
            }

            // 4. Create Photo folder tree: "<Vyapar> - Photo" -> "Bilti", "Bill"
            val folders = ensurePhotoFolders(auth, cleanBusiness, setupId)

            return SheetCreateResult.Success(
                CreatedDriveSetup(
                    spreadsheetId = spreadsheetId,
                    spreadsheetName = sheetTitle,
                    photoFolderId = folders.first,
                    biltiFolderId = folders.second,
                    billFolderId = folders.third,
                )
            )
        } catch (_: IOException) {
            return SheetCreateResult.NetworkError
        } catch (_: Exception) {
            Log.w(TAG, "Sheet create unexpected error")
            return SheetCreateResult.NetworkError
        } finally {
            createMutex.unlock()
        }
    }

    suspend fun readAllTabs(
        accessToken: String,
        spreadsheetId: String,
    ): SheetReadResult {
        val auth = "Bearer $accessToken"
        return try {
            // Check file existence and trash status first
            val metaRes = driveApi.getFile(auth, spreadsheetId)
            when (metaRes.code()) {
                401 -> return SheetReadResult.TokenExpired
                403 -> return SheetReadResult.PermissionDenied
                404 -> return SheetReadResult.MissingOrDeleted
            }
            if (!metaRes.isSuccessful) {
                Log.w(TAG, "Drive getFile failed: HTTP ${metaRes.code()}")
                return SheetReadResult.NetworkError
            }
            val metaObj = JSONObject(metaRes.body()?.string().orEmpty())
            val sheetName = metaObj.optString("name", "Hisaab")
            val appProps = metaObj.optJSONObject("appProperties")
            if (appProps?.optString(SheetSchema.PROP_TYPE).equals(SheetSchema.PROP_TYPE_BACKUP, ignoreCase = true)) {
                return SheetReadResult.BackupFileNotAllowed
            }
            if (metaObj.optBoolean("trashed", false)) {
                return SheetReadResult.Trashed(sheetName)
            }

            val ranges = listOf(
                "'${SheetSchema.TAB_BILTI}'!A:Z",
                "'${SheetSchema.TAB_BILTI_LINE}'!A:Z",
                "'${SheetSchema.TAB_KHARCHA}'!A:Z",
                "'${SheetSchema.TAB_STOCK}'!A:Z",
                "'${SheetSchema.TAB_SUCHI}'!A:Z",
                "'${SheetSchema.TAB_SETTINGS}'!A:Z",
            )
            val valRes = sheetsApi.batchGetValues(auth, spreadsheetId, ranges)
            when (valRes.code()) {
                401 -> return SheetReadResult.TokenExpired
                403 -> return SheetReadResult.PermissionDenied
                404 -> return SheetReadResult.MissingOrDeleted
            }
            if (!valRes.isSuccessful) {
                Log.w(TAG, "Sheet batchGet failed: HTTP ${valRes.code()}")
                return SheetReadResult.NetworkError
            }

            val root = JSONObject(valRes.body()?.string().orEmpty())
            val valueRanges = root.optJSONArray("valueRanges") ?: JSONArray()
            val biltiRows = extractMatrix(valueRanges.optJSONObject(0))
            val lineRows = extractMatrix(valueRanges.optJSONObject(1))
            val kharchaRows = extractMatrix(valueRanges.optJSONObject(2))
            val stockRows = extractMatrix(valueRanges.optJSONObject(3))
            val suchiRows = extractMatrix(valueRanges.optJSONObject(4))
            val settingsRows = extractMatrix(valueRanges.optJSONObject(5))

            val parsed = GoogleSheetsParser.parseAll(
                biltiRows = biltiRows,
                lineRows = lineRows,
                kharchaRows = kharchaRows,
                stockRows = stockRows,
                suchiRows = suchiRows,
                settingsRows = settingsRows,
            )
            SheetReadResult.Success(parsed, sheetName)
        } catch (_: IOException) {
            SheetReadResult.NetworkError
        } catch (_: Exception) {
            Log.w(TAG, "Sheet read unexpected error")
            SheetReadResult.NetworkError
        }
    }

    suspend fun copySpreadsheetBackup(
        accessToken: String,
        spreadsheetId: String,
        backupName: String,
    ): SheetBackupResult {
        val auth = "Bearer $accessToken"
        val cleanName = backupName.trim().ifBlank { "FarmerBook Backup" }
        // Explicitly overwrite appProperties so Drive NEVER inherits farmerbook_type='hisaab_sheet'
        val payload = JSONObject().apply {
            put("name", cleanName)
            put("appProperties", JSONObject().apply {
                put(SheetSchema.PROP_TYPE, SheetSchema.PROP_TYPE_BACKUP)
                put(SheetSchema.PROP_SETUP_ID, "")
            })
        }.toString()
        return try {
            val res = driveApi.copyFile(auth, spreadsheetId, body = payload.toRequestBody(jsonMediaType))
            when (res.code()) {
                401 -> return SheetBackupResult.TokenExpired
                403 -> return SheetBackupResult.PermissionDenied
            }
            if (!res.isSuccessful) {
                Log.w(TAG, "Drive backup copy failed: HTTP ${res.code()}")
                return SheetBackupResult.NetworkError
            }
            val obj = JSONObject(res.body()?.string().orEmpty())
            val id = obj.optString("id")
            val name = obj.optString("name", cleanName)
            val link = obj.optString("webViewLink", "")
            if (id.isBlank()) return SheetBackupResult.NetworkError

            // Defense-in-depth: also patch metadata explicitly to guarantee BACKUP marker
            val patchBody = JSONObject().apply {
                put("appProperties", JSONObject().apply {
                    put(SheetSchema.PROP_TYPE, SheetSchema.PROP_TYPE_BACKUP)
                    put(SheetSchema.PROP_SETUP_ID, "")
                })
            }.toString()
            runCatching {
                driveApi.updateFileMetadata(auth, id, body = patchBody.toRequestBody(jsonMediaType))
            }

            SheetBackupResult.Success(fileId = id, name = name, webViewLink = link)
        } catch (_: IOException) {
            SheetBackupResult.NetworkError
        } catch (_: Exception) {
            Log.w(TAG, "Drive backup copy unexpected error")
            SheetBackupResult.NetworkError
        }
    }

    /**
     * Moves an app-created Drive file/folder to Trash (used ONLY when user explicitly opts in during Account Delete).
     * Never called automatically; default Account Delete leaves Drive files untouched.
     */
    suspend fun trashDriveFile(accessToken: String, fileId: String): Boolean {
        if (accessToken.isBlank() || fileId.isBlank()) return false
        val auth = "Bearer $accessToken"
        val body = JSONObject().apply { put("trashed", true) }.toString()
        return try {
            val res = driveApi.updateFileMetadata(auth, fileId, body = body.toRequestBody(jsonMediaType))
            res.isSuccessful
        } catch (_: Exception) {
            Log.w(TAG, "Drive trash failed")
            false
        }
    }

    private suspend fun ensurePhotoFolders(
        auth: String,
        businessName: String,
        setupId: String,
    ): Triple<String, String, String> {
        val rootId = findOrCreateFolder(auth, "$businessName - Photo", null, SheetSchema.PROP_TYPE_PHOTO_ROOT, setupId)
        val biltiId = if (rootId.isNotBlank()) {
            findOrCreateFolder(auth, "Bilti", rootId, SheetSchema.PROP_TYPE_PHOTO_BILTI, setupId)
        } else ""
        val billId = if (rootId.isNotBlank()) {
            findOrCreateFolder(auth, "Bill", rootId, SheetSchema.PROP_TYPE_PHOTO_BILL, setupId)
        } else ""
        return Triple(rootId, biltiId, billId)
    }

    private suspend fun findOrCreateFolder(
        auth: String,
        name: String,
        parentId: String?,
        propType: String,
        setupId: String,
    ): String {
        val parentClause = if (parentId != null) " and '$parentId' in parents" else ""
        val q = "mimeType='application/vnd.google-apps.folder' and trashed=false and " +
            "appProperties has { key='${SheetSchema.PROP_TYPE}' and value='$propType' }$parentClause"
        val existing = runCatching { driveApi.listFiles(auth, q) }.getOrNull()
        if (existing != null && existing.isSuccessful) {
            val found = parseCandidates(existing.body()?.string().orEmpty()).firstOrNull()
            if (found != null) return found.fileId
        }
        val meta = JSONObject().apply {
            put("name", name)
            put("mimeType", "application/vnd.google-apps.folder")
            if (parentId != null) put("parents", JSONArray().put(parentId))
            put("appProperties", JSONObject().apply {
                put(SheetSchema.PROP_TYPE, propType)
                put(SheetSchema.PROP_SETUP_ID, setupId)
            })
        }.toString()
        val created = runCatching { driveApi.createFile(auth, body = meta.toRequestBody(jsonMediaType)) }.getOrNull()
        return if (created != null && created.isSuccessful) {
            runCatching { JSONObject(created.body()?.string().orEmpty()).getString("id") }.getOrDefault("")
        } else ""
    }

    private fun buildCreateSpreadsheetJson(title: String): String = JSONObject().apply {
        put("properties", JSONObject().apply {
            put("title", title)
            put("locale", SheetSchema.LOCALE)
            put("timeZone", SheetSchema.TIME_ZONE)
        })
        put("sheets", JSONArray().apply {
            SheetSchema.ALL_TABS.forEachIndexed { idx, (tabName, _) ->
                put(JSONObject().apply {
                    put("properties", JSONObject().apply {
                        put("title", tabName)
                        put("index", idx)
                        put("gridProperties", JSONObject().apply {
                            put("frozenRowCount", 1)
                        })
                    })
                })
            }
        })
    }.toString()

    private fun buildInitializeSheetsBatchJson(
        sheetIdByTitle: Map<String, Int>,
        businessName: String,
    ): String {
        val requests = JSONArray()

        SheetSchema.ALL_TABS.forEach { (tabName, headers) ->
            val sheetId = sheetIdByTitle[tabName] ?: return@forEach
            val rows = mutableListOf<List<String>>()
            rows += headers
            if (tabName == SheetSchema.TAB_SETTINGS) rows += SheetSchema.initialSettingsRows(businessName)
            if (tabName == SheetSchema.TAB_SUCHI) rows += SheetSchema.initialSuchiRows()

            // Write header + initial rows strictly as stringValue (never formula)
            requests.put(JSONObject().apply {
                put("updateCells", JSONObject().apply {
                    put("start", JSONObject().apply {
                        put("sheetId", sheetId)
                        put("rowIndex", 0)
                        put("columnIndex", 0)
                    })
                    put("fields", "userEnteredValue,userEnteredFormat.textFormat.bold")
                    put("rows", JSONArray().apply {
                        rows.forEachIndexed { rIdx, rowVals ->
                            put(JSONObject().apply {
                                put("values", JSONArray().apply {
                                    rowVals.forEach { textVal ->
                                        put(JSONObject().apply {
                                            put("userEnteredValue", JSONObject().apply {
                                                put("stringValue", textVal)
                                            })
                                            if (rIdx == 0) {
                                                put("userEnteredFormat", JSONObject().apply {
                                                    put("textFormat", JSONObject().apply {
                                                        put("bold", true)
                                                    })
                                                })
                                            }
                                        })
                                    }
                                })
                            })
                        }
                    })
                })
            })
        }

        return JSONObject().apply { put("requests", requests) }.toString()
    }

    private fun extractSheetIds(createdObj: JSONObject): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        val sheets = createdObj.optJSONArray("sheets") ?: return result
        for (i in 0 until sheets.length()) {
            val props = sheets.optJSONObject(i)?.optJSONObject("properties") ?: continue
            result[props.getString("title")] = props.getInt("sheetId")
        }
        return result
    }

    private fun parseCandidates(bodyJson: String): List<DriveSheetCandidate> {
        val root = runCatching { JSONObject(bodyJson) }.getOrNull() ?: return emptyList()
        val files = root.optJSONArray("files") ?: return emptyList()
        return buildList {
            for (i in 0 until files.length()) {
                val f = files.optJSONObject(i) ?: continue
                val props = f.optJSONObject("appProperties")
                add(
                    DriveSheetCandidate(
                        fileId = f.optString("id"),
                        name = f.optString("name"),
                        trashed = f.optBoolean("trashed", false),
                        modifiedTime = f.optString("modifiedTime"),
                        setupId = props?.optString(SheetSchema.PROP_SETUP_ID).orEmpty(),
                        farmerBookType = props?.optString(SheetSchema.PROP_TYPE).orEmpty(),
                    )
                )
            }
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
        private const val TAG = "FarmerBookDrive"
    }
}
