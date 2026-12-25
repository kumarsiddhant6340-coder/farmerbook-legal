package `in`.farmerbook.app

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import `in`.farmerbook.app.data.google.DriveDiscoveryResult
import `in`.farmerbook.app.data.google.GoogleDriveRestApi
import `in`.farmerbook.app.data.google.GoogleSheetService
import `in`.farmerbook.app.data.google.GoogleSheetsRestApi
import `in`.farmerbook.app.data.google.SheetBackupResult
import `in`.farmerbook.app.data.google.SheetReadResult
import `in`.farmerbook.app.data.local.BiltiEntity
import `in`.farmerbook.app.data.local.FarmerBookDatabase
import `in`.farmerbook.app.data.preferences.AppPreferences
import `in`.farmerbook.app.data.sync.RealSheetRepository
import `in`.farmerbook.app.domain.SheetSchema
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FarmerBookPhase7Test {

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun jsonResponse(body: String): Response<ResponseBody> =
        Response.success(body.toResponseBody(jsonType))

    private fun errorResponse(code: Int): Response<ResponseBody> =
        Response.error(code, """{"error":{"code":$code}}""".toResponseBody(jsonType))

    private class RecordingDriveApi(
        var listHandler: (String) -> Response<ResponseBody> = { defaultErr(500) },
        var getHandler: (String) -> Response<ResponseBody> = { defaultErr(404) },
        var copyHandler: (String, String) -> Response<ResponseBody> = { _, _ -> defaultErr(500) },
        var updateHandler: (String, String) -> Response<ResponseBody> = { id, _ ->
            Response.success("""{"id":"$id"}""".toResponseBody("application/json".toMediaType()))
        },
    ) : GoogleDriveRestApi {
        val copyRequests = mutableListOf<Pair<String, String>>()
        val updatedMeta = mutableListOf<Pair<String, String>>()

        override suspend fun listFiles(
            authHeader: String,
            query: String,
            fields: String,
            spaces: String,
            pageSize: Int,
        ): Response<ResponseBody> = listHandler(query)

        override suspend fun getFile(
            authHeader: String,
            fileId: String,
            fields: String,
        ): Response<ResponseBody> = getHandler(fileId)

        override suspend fun createFile(
            authHeader: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> = defaultErr(501)

        override suspend fun updateFileMetadata(
            authHeader: String,
            fileId: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> {
            val raw = Buffer().also { body.writeTo(it) }.readUtf8()
            updatedMeta += fileId to raw
            return updateHandler(fileId, raw)
        }

        override suspend fun uploadMultipartFile(
            authHeader: String,
            uploadType: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> = defaultErr(501)

        override suspend fun copyFile(
            authHeader: String,
            fileId: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> {
            val raw = Buffer().also { body.writeTo(it) }.readUtf8()
            copyRequests += fileId to raw
            return copyHandler(fileId, raw)
        }

        private companion object {
            fun defaultErr(code: Int): Response<ResponseBody> =
                Response.error(code, "{}".toResponseBody("application/json".toMediaType()))
        }
    }

    private class UnusedSheetsApi : GoogleSheetsRestApi {
        override suspend fun createSpreadsheet(authHeader: String, body: RequestBody): Response<ResponseBody> =
            Response.error(501, "{}".toResponseBody("application/json".toMediaType()))
        override suspend fun getSpreadsheetMetadata(authHeader: String, spreadsheetId: String, fields: String): Response<ResponseBody> =
            Response.error(501, "{}".toResponseBody("application/json".toMediaType()))
        override suspend fun batchUpdate(authHeader: String, spreadsheetId: String, body: RequestBody): Response<ResponseBody> =
            Response.error(501, "{}".toResponseBody("application/json".toMediaType()))
        override suspend fun batchGetValues(
            authHeader: String,
            spreadsheetId: String,
            ranges: List<String>,
            valueRenderOption: String,
            dateTimeRenderOption: String,
        ): Response<ResponseBody> =
            Response.error(501, "{}".toResponseBody("application/json".toMediaType()))
    }

    @Test
    fun backupCopyTagsFileAsBackupAndClearsSetupId() = runTest {
        val drive = RecordingDriveApi(
            copyHandler = { _, _ ->
                jsonResponse("""{"id":"backup_123","name":"FarmerBook - Backup 2026-12-25","webViewLink":"https://example/backup"}""")
            },
        )
        val service = GoogleSheetService(drive, UnusedSheetsApi())

        val result = service.copySpreadsheetBackup("tok", "main_sheet_1", "FarmerBook - Backup 2026-12-25")
        assertTrue(result is SheetBackupResult.Success)
        assertEquals(1, drive.copyRequests.size)
        val copyBody = JSONObject(drive.copyRequests.first().second)
        val props = copyBody.getJSONObject("appProperties")
        assertEquals(SheetSchema.PROP_TYPE_BACKUP, props.getString(SheetSchema.PROP_TYPE))
        assertEquals("", props.getString(SheetSchema.PROP_SETUP_ID))

        // Defense-in-depth metadata PATCH also reinforces BACKUP tag
        assertEquals(1, drive.updatedMeta.size)
        assertEquals("backup_123", drive.updatedMeta.first().first)
        val patchProps = JSONObject(drive.updatedMeta.first().second).getJSONObject("appProperties")
        assertEquals(SheetSchema.PROP_TYPE_BACKUP, patchProps.getString(SheetSchema.PROP_TYPE))
        assertEquals("", patchProps.getString(SheetSchema.PROP_SETUP_ID))
    }

    @Test
    fun discoverSheetsStrictlyExcludesBackupCopies() = runTest {
        val drive = RecordingDriveApi(
            listHandler = {
                val files = JSONArray()
                    .put(
                        JSONObject()
                            .put("id", "backup_sheet_99")
                            .put("name", "FarmerBook - Backup 2026-12-24")
                            .put("trashed", false)
                            .put("appProperties", JSONObject().put(SheetSchema.PROP_TYPE, SheetSchema.PROP_TYPE_BACKUP)),
                    )
                    .put(
                        JSONObject()
                            .put("id", "real_sheet_1")
                            .put("name", "FarmerBook Hisaab")
                            .put("trashed", false)
                            .put("appProperties", JSONObject().put(SheetSchema.PROP_TYPE, SheetSchema.PROP_TYPE_SHEET)),
                    )
                jsonResponse(JSONObject().put("files", files).toString())
            },
        )
        val service = GoogleSheetService(drive, UnusedSheetsApi())

        val result = service.discoverSheets("tok")
        assertTrue(result is DriveDiscoveryResult.SingleActive)
        assertEquals("real_sheet_1", (result as DriveDiscoveryResult.SingleActive).sheet.fileId)
    }

    @Test
    fun discoverSheetsReturnsNoneFoundWhenOnlyBackupExists() = runTest {
        val drive = RecordingDriveApi(
            listHandler = {
                val files = JSONArray().put(
                    JSONObject()
                        .put("id", "backup_only")
                        .put("name", "FarmerBook - Backup")
                        .put("trashed", false)
                        .put("appProperties", JSONObject().put(SheetSchema.PROP_TYPE, SheetSchema.PROP_TYPE_BACKUP)),
                )
                jsonResponse(JSONObject().put("files", files).toString())
            },
        )
        val service = GoogleSheetService(drive, UnusedSheetsApi())

        val result = service.discoverSheets("tok")
        assertEquals(DriveDiscoveryResult.NoneFound, result)
    }

    @Test
    fun readAllTabsRejectsBackupTaggedSpreadsheet() = runTest {
        val drive = RecordingDriveApi(
            getHandler = {
                jsonResponse(
                    JSONObject()
                        .put("id", "backup_1")
                        .put("name", "FarmerBook - Backup")
                        .put("trashed", false)
                        .put("appProperties", JSONObject().put(SheetSchema.PROP_TYPE, SheetSchema.PROP_TYPE_BACKUP))
                        .toString(),
                )
            },
        )
        val service = GoogleSheetService(drive, UnusedSheetsApi())

        val result = service.readAllTabs("tok", "backup_1")
        assertEquals(SheetReadResult.BackupFileNotAllowed, result)
    }

    @Test
    fun trashDriveFileSendsTrashedTrueAndHandlesFailure() = runTest {
        var shouldSucceed = true
        val drive = RecordingDriveApi(
            updateHandler = { id, _ ->
                if (shouldSucceed) jsonResponse("""{"id":"$id","trashed":true}""") else errorResponse(500)
            },
        )
        val service = GoogleSheetService(drive, UnusedSheetsApi())

        assertTrue(service.trashDriveFile("tok", "file_abc"))
        assertEquals("file_abc", drive.updatedMeta.first().first)
        assertTrue(JSONObject(drive.updatedMeta.first().second).getBoolean("trashed"))

        shouldSucceed = false
        assertFalse(service.trashDriveFile("tok", "file_fail"))
    }

    @Test
    fun accountDeleteLocalWipeClearsDbFilesAndPreferences() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = FarmerBookDatabase.getInstance(app)
        val sub = "sub_test_del"
        db.dao().upsertBilti(
            BiltiEntity(
                ownerSub = sub,
                biltiId = "b_del_1",
                dinakIso = "2026-12-20",
                party = "Demo Party",
                farm = "Demo Farm",
                grahak = "",
                biltiNo = "1",
                photoLink = "",
                parapatStr = null,
                note = "",
                haalat = "CHALU",
                rev = 1,
                updatedAtIso = "2026-12-20T10:00:00Z",
                syncStatus = "PENDING",
            ),
        )
        val pendingPhoto = File(app.filesDir, "pending_photos/p1.jpg").apply {
            parentFile?.mkdirs()
            writeText("img")
        }
        val logoFile = File(app.filesDir, "branding/logo.jpg").apply {
            parentFile?.mkdirs()
            writeText("logo")
        }
        val pdfFile = File(app.cacheDir, "shared_pdfs/tmp.pdf").apply {
            parentFile?.mkdirs()
            writeText("pdf")
        }
        val prefs = AppPreferences(app)
        prefs.startRealSheetMode()
        prefs.setBusinessName("Test Vyapar")
        prefs.setBusinessLogoPath(logoFile.absolutePath)

        val repo = RealSheetRepository(app)
        repo.wipeAllLocalDataForAccountDelete(sub)
        prefs.clearAllForAccountDelete()

        assertTrue(db.dao().getBiltis(sub).isEmpty())
        assertFalse(pendingPhoto.exists())
        assertFalse(logoFile.exists())
        assertFalse(pdfFile.exists())
        assertFalse(prefs.state.value.onboardingCompleted)
        assertEquals("", prefs.state.value.businessName)
        assertEquals("", prefs.state.value.businessLogoPath)
        assertFalse(prefs.state.value.wifiOnlyPhotoUpload)
        assertFalse(prefs.state.value.lowStockNotificationsEnabled)
    }

    @Test
    fun playStoreTitleAndIdentityFollowPolicyConstraints() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val title = app.getString(R.string.play_store_title)
        assertEquals("FarmerBook: Bikri Hisab", title)
        assertTrue("Play Store title must be <= 30 chars", title.length <= 30)
        assertFalse(title.lowercase().contains("best"))
        assertFalse(title.lowercase().contains("#1"))
        assertFalse(title.lowercase().contains("free"))
        assertEquals("in.farmerbook.app", BuildConfig.APPLICATION_ID)
        assertEquals("1.0.0", BuildConfig.VERSION_NAME)
        assertEquals(1, BuildConfig.VERSION_CODE)
        assertTrue(app.getString(R.string.privacy_policy_url).startsWith("https://"))
        assertTrue(app.getString(R.string.account_delete_url).startsWith("https://"))
        assertEquals("kumarsiddhant6340@gmail.com", app.getString(R.string.support_email))
    }
}
