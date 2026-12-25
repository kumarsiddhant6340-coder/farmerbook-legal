package `in`.farmerbook.app

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import `in`.farmerbook.app.data.auth.GoogleAuthManager
import `in`.farmerbook.app.data.google.DriveDiscoveryResult
import `in`.farmerbook.app.data.google.GoogleDriveRestApi
import `in`.farmerbook.app.data.google.GoogleSheetService
import `in`.farmerbook.app.data.google.GoogleSheetsRestApi
import `in`.farmerbook.app.data.google.SheetCreateResult
import `in`.farmerbook.app.data.google.SheetReadResult
import `in`.farmerbook.app.data.preferences.AppLanguage
import `in`.farmerbook.app.data.preferences.AppPreferences
import `in`.farmerbook.app.domain.SheetSchema
import `in`.farmerbook.app.ui.LocalizedContent
import `in`.farmerbook.app.ui.createLocalizedContext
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FarmerBookPhase3Test {

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun jsonResponse(body: String): Response<ResponseBody> =
        Response.success(body.toResponseBody(jsonType))

    private fun errorResponse(code: Int): Response<ResponseBody> =
        Response.error(code, """{"error":{"code":$code}}""".toResponseBody(jsonType))

    private fun readBody(body: RequestBody): String {
        val buf = Buffer()
        body.writeTo(buf)
        return buf.readUtf8()
    }

    private class FakeDriveApi(
        var listHandler: (String) -> Response<ResponseBody> = { defaultError(500) },
        var getHandler: (String) -> Response<ResponseBody> = { defaultError(404) },
        var createHandler: (String) -> Response<ResponseBody> = { defaultError(500) },
        var updateHandler: (String, String) -> Response<ResponseBody> = { id, _ ->
            Response.success("""{"id":"$id"}""".toResponseBody("application/json".toMediaType()))
        },
    ) : GoogleDriveRestApi {
        val createdBodies = mutableListOf<String>()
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
        ): Response<ResponseBody> {
            val buf = Buffer().also { body.writeTo(it) }.readUtf8()
            createdBodies += buf
            return createHandler(buf)
        }

        override suspend fun updateFileMetadata(
            authHeader: String,
            fileId: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> {
            val buf = Buffer().also { body.writeTo(it) }.readUtf8()
            updatedMeta += fileId to buf
            return updateHandler(fileId, buf)
        }

        override suspend fun uploadMultipartFile(
            authHeader: String,
            uploadType: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> = defaultError(501)

        override suspend fun copyFile(
            authHeader: String,
            fileId: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> = defaultError(501)
    }

    private class FakeSheetsApi(
        var createHandler: (String) -> Response<ResponseBody> = { defaultError(500) },
        var batchUpdateHandler: (String, String) -> Response<ResponseBody> = { _, _ ->
            Response.success("{}".toResponseBody("application/json".toMediaType()))
        },
        var batchGetHandler: (String, List<String>) -> Response<ResponseBody> = { _, _ -> defaultError(404) },
    ) : GoogleSheetsRestApi {
        var lastCreateBody: String? = null
        var lastBatchUpdateBody: String? = null
        var createCalls: Int = 0

        override suspend fun createSpreadsheet(
            authHeader: String,
            body: RequestBody,
        ): Response<ResponseBody> {
            createCalls++
            val buf = Buffer().also { body.writeTo(it) }.readUtf8()
            lastCreateBody = buf
            return createHandler(buf)
        }

        override suspend fun batchUpdate(
            authHeader: String,
            spreadsheetId: String,
            body: RequestBody,
        ): Response<ResponseBody> {
            val buf = Buffer().also { body.writeTo(it) }.readUtf8()
            lastBatchUpdateBody = buf
            return batchUpdateHandler(spreadsheetId, buf)
        }

        override suspend fun batchGetValues(
            authHeader: String,
            spreadsheetId: String,
            ranges: List<String>,
            valueRenderOption: String,
            dateTimeRenderOption: String,
        ): Response<ResponseBody> = batchGetHandler(spreadsheetId, ranges)

        override suspend fun getSpreadsheetMetadata(
            authHeader: String,
            spreadsheetId: String,
            fields: String,
        ): Response<ResponseBody> = defaultError(501)
    }

    companion object {
        private fun defaultError(code: Int): Response<ResponseBody> =
            Response.error(code, """{"error":{"code":$code}}""".toResponseBody("application/json; charset=utf-8".toMediaType()))
    }

    @Test
    fun authScope_isStrictlyDriveFileOnly() {
        assertEquals("https://www.googleapis.com/auth/drive.file", GoogleAuthManager.DRIVE_FILE_SCOPE)
    }

    @Test
    fun discoverSheets_singleActiveConnects() = runTest {
        val drive = FakeDriveApi(
            listHandler = {
                jsonResponse("""{"files":[{"id":"sheet-1","name":"Ram - Hisaab","trashed":false}]}""")
            }
        )
        val service = GoogleSheetService(drive, FakeSheetsApi())
        val res = service.discoverSheets("tok")
        assertTrue(res is DriveDiscoveryResult.SingleActive)
        assertEquals("sheet-1", (res as DriveDiscoveryResult.SingleActive).sheet.fileId)
    }

    @Test
    fun discoverSheets_multipleActiveReturnsPickerResult() = runTest {
        val drive = FakeDriveApi(
            listHandler = {
                jsonResponse(
                    """{"files":[
                        {"id":"s1","name":"A - Hisaab","trashed":false},
                        {"id":"s2","name":"B - Hisaab","trashed":false}
                    ]}"""
                )
            }
        )
        val service = GoogleSheetService(drive, FakeSheetsApi())
        val res = service.discoverSheets("tok")
        assertTrue(res is DriveDiscoveryResult.MultipleActive)
        assertEquals(2, (res as DriveDiscoveryResult.MultipleActive).sheets.size)
    }

    @Test
    fun discoverSheets_onlyTrashedReportsTrashed() = runTest {
        val drive = FakeDriveApi(
            listHandler = {
                jsonResponse("""{"files":[{"id":"s-trash","name":"Old - Hisaab","trashed":true}]}""")
            }
        )
        val service = GoogleSheetService(drive, FakeSheetsApi())
        val res = service.discoverSheets("tok")
        assertTrue(res is DriveDiscoveryResult.OnlyTrashed)
        assertEquals("Old - Hisaab", (res as DriveDiscoveryResult.OnlyTrashed).sheet.name)
    }

    @Test
    fun discoverSheets_401And403MappedSafely() = runTest {
        val s401 = GoogleSheetService(FakeDriveApi(listHandler = { errorResponse(401) }), FakeSheetsApi())
        assertEquals(DriveDiscoveryResult.TokenExpired, s401.discoverSheets("tok"))

        val s403 = GoogleSheetService(FakeDriveApi(listHandler = { errorResponse(403) }), FakeSheetsApi())
        assertEquals(DriveDiscoveryResult.PermissionDenied, s403.discoverSheets("tok"))
    }

    @Test
    fun readAllTabs_404AndTrashedHandled() = runTest {
        val s404 = GoogleSheetService(FakeDriveApi(getHandler = { errorResponse(404) }), FakeSheetsApi())
        assertEquals(SheetReadResult.MissingOrDeleted, s404.readAllTabs("tok", "missing"))

        val sTrash = GoogleSheetService(
            FakeDriveApi(getHandler = { jsonResponse("""{"id":"t1","name":"Kisan - Hisaab","trashed":true}""") }),
            FakeSheetsApi(),
        )
        val res = sTrash.readAllTabs("tok", "t1")
        assertTrue(res is SheetReadResult.Trashed)
        assertEquals("Kisan - Hisaab", (res as SheetReadResult.Trashed).sheetName)
    }

    @Test
    fun createSheet_reusesExistingActiveSheetAndPreventsDuplicate() = runTest {
        var folderCounter = 1
        val drive = FakeDriveApi(
            listHandler = { q ->
                if (q.contains("spreadsheet")) {
                    jsonResponse("""{"files":[{"id":"existing-1","name":"Purana - Hisaab","trashed":false}]}""")
                } else {
                    jsonResponse("""{"files":[]}""")
                }
            },
            createHandler = { jsonResponse("""{"id":"folder-${folderCounter++}"}""") },
        )
        val sheets = FakeSheetsApi()
        val service = GoogleSheetService(drive, sheets)

        val res = service.createSheetAndFolders("tok", "Purana", setupId = "setup-1")
        assertTrue(res is SheetCreateResult.Success)
        assertEquals("existing-1", (res as SheetCreateResult.Success).setup.spreadsheetId)
        assertEquals(0, sheets.createCalls)
    }

    @Test
    fun createSheet_blocksBlindCreateWhenMultipleOrTrashedExist() = runTest {
        val multiDrive = FakeDriveApi(
            listHandler = {
                jsonResponse(
                    """{"files":[
                        {"id":"s1","name":"A","trashed":false,"appProperties":{"farmerbook_setup_id":"other-1"}},
                        {"id":"s2","name":"B","trashed":false,"appProperties":{"farmerbook_setup_id":"other-2"}}
                    ]}"""
                )
            }
        )
        val multiSheets = FakeSheetsApi()
        val multiRes = GoogleSheetService(multiDrive, multiSheets).createSheetAndFolders("tok", "NewBiz", "setup-9")
        assertTrue(multiRes is SheetCreateResult.MultipleSheetsFound)
        assertEquals(0, multiSheets.createCalls)

        val trashDrive = FakeDriveApi(
            listHandler = { jsonResponse("""{"files":[{"id":"t1","name":"Old","trashed":true}]}""") }
        )
        val trashSheets = FakeSheetsApi()
        val trashRes = GoogleSheetService(trashDrive, trashSheets).createSheetAndFolders("tok", "NewBiz", "setup-9")
        assertTrue(trashRes is SheetCreateResult.TrashedSheetExists)
        assertEquals(0, trashSheets.createCalls)
    }

    @Test
    fun createSheet_buildsIndianLocaleFrozenBoldHeaderStringValueJsonAndFolders() = runTest {
        var folderCounter = 1
        val drive = FakeDriveApi(
            listHandler = { jsonResponse("""{"files":[]}""") },
            createHandler = { jsonResponse("""{"id":"folder-${folderCounter++}"}""") },
        )
        val sheets = FakeSheetsApi(
            createHandler = {
                val tabsJson = JSONArray().apply {
                    SheetSchema.ALL_TABS.forEachIndexed { idx, (name, _) ->
                        put(
                            JSONObject().put(
                                "properties",
                                JSONObject().put("title", name).put("sheetId", idx + 1),
                            )
                        )
                    }
                }
                jsonResponse(JSONObject().put("spreadsheetId", "new-sheet-99").put("sheets", tabsJson).toString())
            }
        )

        val res = GoogleSheetService(drive, sheets).createSheetAndFolders("tok", "Patel Fresh", setupId = "sid-42")
        assertTrue(res is SheetCreateResult.Success)
        val setup = (res as SheetCreateResult.Success).setup
        assertEquals("new-sheet-99", setup.spreadsheetId)
        assertEquals("Patel Fresh - Hisaab", setup.spreadsheetName)

        // Verify createSpreadsheet JSON
        val createJson = JSONObject(sheets.lastCreateBody!!)
        val props = createJson.getJSONObject("properties")
        assertEquals("en_IN", props.getString("locale"))
        assertEquals("Asia/Kolkata", props.getString("timeZone"))
        val tabs = createJson.getJSONArray("sheets")
        assertEquals(7, tabs.length())
        for (i in 0 until tabs.length()) {
            val grid = tabs.getJSONObject(i).getJSONObject("properties").getJSONObject("gridProperties")
            assertEquals(1, grid.getInt("frozenRowCount"))
        }

        // Verify batchUpdate writes stringValue + bold header row 1
        val batchJson = JSONObject(sheets.lastBatchUpdateBody!!)
        val firstUpdate = batchJson.getJSONArray("requests").getJSONObject(0).getJSONObject("updateCells")
        val firstHeaderCell = firstUpdate.getJSONArray("rows").getJSONObject(0).getJSONArray("values").getJSONObject(0)
        assertTrue(firstHeaderCell.getJSONObject("userEnteredValue").has("stringValue"))
        assertTrue(firstHeaderCell.getJSONObject("userEnteredFormat").getJSONObject("textFormat").getBoolean("bold"))

        // Verify Drive appProperties tag & 3 folders (Photo root, Bilti, Bill)
        assertEquals(1, drive.updatedMeta.size)
        assertTrue(drive.updatedMeta.first().second.contains("sid-42"))
        assertEquals(3, drive.createdBodies.size)
        assertTrue(drive.createdBodies[0].contains("Patel Fresh - Photo"))
        assertTrue(drive.createdBodies[1].contains("\"Bilti\""))
        assertTrue(drive.createdBodies[2].contains("\"Bill\""))
    }

    @Test
    fun modeSwitches_clearFormDraftForDemoRealIsolation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = AppPreferences(app)

        prefs.startDemoMode()
        prefs.saveDraftJson("""{"party":"Demo Party"}""")
        assertTrue(prefs.state.value.demoModeActive)
        assertEquals("""{"party":"Demo Party"}""", prefs.readDraftJson())

        prefs.startRealSheetMode()
        assertTrue(prefs.state.value.onboardingCompleted)
        assertFalse(prefs.state.value.demoModeActive)
        assertNull(prefs.readDraftJson())

        prefs.saveDraftJson("""{"party":"Draft"}""")
        prefs.returnToOnboarding()
        assertFalse(prefs.state.value.onboardingCompleted)
        assertFalse(prefs.state.value.demoModeActive)
        assertNull(prefs.readDraftJson())
    }

    @Test
    fun mainActivity_launchesWithoutActivityResultRegistryOwnerCrash() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        controller.destroy()
    }

    @Test
    fun allThreeLanguages_preserveActivityChainAndRotateCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = AppPreferences(app)

        AppLanguage.entries.forEach { lang ->
            prefs.setLanguage(lang)
            val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
            val activity = controller.get()
            val localized = createLocalizedContext(activity, lang)
            var cur: Context? = localized
            var foundActivity = false
            while (cur != null) {
                if (cur === activity) {
                    foundActivity = true
                    break
                }
                cur = (cur as? ContextWrapper)?.baseContext
            }
            assertTrue("Activity wrapper chain lost for $lang", foundActivity)

            // Simulate screen rotation
            val recreated = controller.recreate()
            recreated.destroy()
        }
    }

    @Test
    fun localizedContent_composesDriveLauncherPhotoPickerAndBackHandlerInAllLanguages() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = AppPreferences(app)

        AppLanguage.entries.forEach { lang ->
            prefs.setLanguage(lang)
            val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
            val activity = controller.get()
            var composedOk = false
            var ownerOk = false
            var backOwnerOk = false
            var ctxHasActivity = false

            // Wait: use Compose via Activity.setContent inside a real ComponentActivity
            val composeView = androidx.compose.ui.platform.ComposeView(activity).apply {
                setContent {
                    LocalizedContent(language = lang) {
                        ownerOk = LocalActivityResultRegistryOwner.current != null
                        backOwnerOk = LocalOnBackPressedDispatcherOwner.current != null
                        val currentCtx = LocalContext.current
                        ctxHasActivity = generateSequence(currentCtx) { (it as? ContextWrapper)?.baseContext }
                            .any { it === activity }
                        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
                        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { }
                        BackHandler(enabled = true) { }
                        composedOk = true
                    }
                }
            }
            activity.setContentView(composeView)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

            assertTrue("Compose failed inside LocalizedContent for $lang", composedOk)
            assertTrue("LocalActivityResultRegistryOwner null for $lang", ownerOk)
            assertTrue("LocalOnBackPressedDispatcherOwner null for $lang", backOwnerOk)
            assertTrue("LocalContext lost Activity chain for $lang", ctxHasActivity)

            val localized = createLocalizedContext(activity, lang)
            assertTrue(localized.getString(R.string.auth_drive_permission_title).isNotBlank())
            assertTrue(localized.getString(R.string.auth_err_code_label, "10").contains("10"))
            controller.destroy()
        }
    }

    @Test
    fun errorFormatting_includesStatusCodeAndRedactsSensitiveStrings() {
        val devErr = ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR, "SHA-1 mismatch"))
        assertEquals("DEVELOPER_ERROR (10)", GoogleAuthManager.formatApiErrorCode(devErr))

        val sanitized = GoogleAuthManager.sanitizeErrorDetail(
            "Failed for user@example.com token ya29.abc_123 client 123456-abc.apps.googleusercontent.com"
        )
        assertFalse(sanitized.contains("user@example.com"))
        assertFalse(sanitized.contains("ya29.abc_123"))
        assertFalse(sanitized.contains("123456-abc.apps.googleusercontent.com"))
        assertTrue(sanitized.contains("[redacted]"))
        assertTrue(sanitized.contains("[client-id]"))
    }
}
