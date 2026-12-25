package `in`.farmerbook.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import `in`.farmerbook.app.data.google.GoogleDriveRestApi
import `in`.farmerbook.app.data.google.GoogleSheetWriter
import `in`.farmerbook.app.data.google.GoogleSheetsRestApi
import `in`.farmerbook.app.data.local.BiltiEntityMapper
import `in`.farmerbook.app.data.local.FarmerBookDatabase
import `in`.farmerbook.app.data.local.PhotoQueueEntity
import `in`.farmerbook.app.data.local.PhotoStatuses
import `in`.farmerbook.app.data.local.QueueOperations
import `in`.farmerbook.app.data.local.SyncQueueEntity
import `in`.farmerbook.app.data.local.SyncStatuses
import `in`.farmerbook.app.data.photo.PhotoProcessor
import `in`.farmerbook.app.data.sync.FarmerBookSyncEngine
import `in`.farmerbook.app.data.sync.RealSheetRepository
import `in`.farmerbook.app.data.sync.SyncRunResult
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiLine
import `in`.farmerbook.app.domain.LineType
import `in`.farmerbook.app.domain.RateUnit
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.SheetSchema
import `in`.farmerbook.app.ui.viewmodel.FarmerBookViewModel
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FarmerBookPhase4Test {

    private lateinit var context: Context
    private lateinit var db: FarmerBookDatabase

    private val biltiHeaders = listOf(
        "BiltiID", "Dinak", "Party", "Farm", "Grahak", "Bilti No",
        "Photo Link", "Kul Peti", "Kul Wajan", "Kul Rakam", "Parapat",
        "Note", "Haalat", "Rev", "Badla Kab",
    )
    private val lineHeaders = listOf(
        "LineID", "BiltiID", "Kram", "Maal", "Prakar", "Variety",
        "Peti", "Wajan", "Rate", "Rate Unit", "Rakam", "Haalat", "Rev",
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FarmerBookDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleBilti(id: String = "b-100", rev: Int = 1, note: String = "ok") = Bilti(
        biltiId = id,
        dinak = LocalDate.of(2026, 4, 2),
        party = "Kisan Mandi",
        farm = "North Bag",
        note = note,
        parapat = null,
        haalat = RecordStatus.CHALU,
        rev = rev,
        lines = listOf(
            BiltiLine(
                lineId = "$id-l1",
                biltiId = id,
                order = 1,
                maal = "Tamatar",
                prakar = LineType.VARIETY,
                peti = BigDecimal("10"),
                wajan = BigDecimal("50"),
                rate = null,
                rateUnit = RateUnit.KG,
                rakam = null,
                rev = rev,
            ),
        ),
    )

    private class FakeSheetsApi(
        var biltiRows: MutableList<List<String>> = mutableListOf(),
        var lineRows: MutableList<List<String>> = mutableListOf(),
        var batchUpdateCode: Int = 200,
        var failFirstBatchWithIo: Boolean = false,
    ) : GoogleSheetsRestApi {
        val capturedBatchBodies = mutableListOf<String>()
        private var batchCalls = 0

        override suspend fun createSpreadsheet(authHeader: String, body: RequestBody): Response<ResponseBody> =
            Response.success("{}".toResponseBody("application/json".toMediaType()))

        override suspend fun batchGetValues(
            authHeader: String,
            spreadsheetId: String,
            ranges: List<String>,
            valueRenderOption: String,
            dateTimeRenderOption: String,
        ): Response<ResponseBody> {
            val vr = JSONArray().apply {
                put(JSONObject().put("values", rowsToJson(biltiRows)))
                put(JSONObject().put("values", rowsToJson(lineRows)))
                put(JSONObject().put("values", JSONArray())) // Kharcha
                put(JSONObject().put("values", JSONArray())) // Stock
                put(JSONObject().put("values", JSONArray())) // Suchi
                put(JSONObject().put("values", JSONArray())) // Badlav Log
            }
            return Response.success(JSONObject().put("valueRanges", vr).toString().toResponseBody("application/json".toMediaType()))
        }

        override suspend fun getSpreadsheetMetadata(
            authHeader: String,
            spreadsheetId: String,
            fields: String,
        ): Response<ResponseBody> {
            val sheets = JSONArray().apply {
                put(sheetMeta(10, SheetSchema.TAB_BILTI))
                put(sheetMeta(20, SheetSchema.TAB_BILTI_LINE))
                put(sheetMeta(25, SheetSchema.TAB_KHARCHA))
                put(sheetMeta(26, SheetSchema.TAB_STOCK))
                put(sheetMeta(30, SheetSchema.TAB_BADLAV_LOG))
                put(sheetMeta(40, SheetSchema.TAB_SUCHI))
            }
            return Response.success(JSONObject().put("sheets", sheets).toString().toResponseBody("application/json".toMediaType()))
        }

        override suspend fun batchUpdate(authHeader: String, spreadsheetId: String, body: RequestBody): Response<ResponseBody> {
            batchCalls++
            val buf = Buffer()
            body.writeTo(buf)
            capturedBatchBodies += buf.readUtf8()
            if (failFirstBatchWithIo && batchCalls == 1) {
                throw java.io.IOException("Simulated timeout after server applied")
            }
            return if (batchUpdateCode in 200..299) {
                Response.success("{}".toResponseBody("application/json".toMediaType()))
            } else {
                Response.error(batchUpdateCode, "err".toResponseBody("application/json".toMediaType()))
            }
        }

        private fun sheetMeta(id: Int, title: String) =
            JSONObject().put("properties", JSONObject().put("sheetId", id).put("title", title))

        private fun rowsToJson(rows: List<List<String>>) = JSONArray().apply {
            rows.forEach { r -> put(JSONArray().apply { r.forEach { put(it) } }) }
        }
    }

    private class FakeDriveApi(
        var uploadCode: Int = 200,
        var existingFilesJson: String = """{"files":[]}""",
        var uploadedFileId: String = "drv-photo-1",
        var uploadedWebLink: String = "https://drive.google.com/file/d/drv-photo-1/view",
    ) : GoogleDriveRestApi {
        var uploadCalls = 0

        override suspend fun listFiles(
            authHeader: String,
            query: String,
            fields: String,
            spaces: String,
            pageSize: Int,
        ): Response<ResponseBody> =
            Response.success(existingFilesJson.toResponseBody("application/json".toMediaType()))

        override suspend fun getFile(
            authHeader: String,
            fileId: String,
            fields: String,
        ): Response<ResponseBody> =
            Response.success("{}".toResponseBody("application/json".toMediaType()))

        override suspend fun createFile(
            authHeader: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> =
            Response.success("{}".toResponseBody("application/json".toMediaType()))

        override suspend fun updateFileMetadata(
            authHeader: String,
            fileId: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> =
            Response.success("{}".toResponseBody("application/json".toMediaType()))

        override suspend fun uploadMultipartFile(
            authHeader: String,
            uploadType: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> {
            uploadCalls++
            return if (uploadCode in 200..299) {
                val json = JSONObject()
                    .put("id", uploadedFileId)
                    .put("webViewLink", uploadedWebLink)
                    .toString()
                Response.success(json.toResponseBody("application/json".toMediaType()))
            } else {
                Response.error(uploadCode, "upload fail".toResponseBody("application/json".toMediaType()))
            }
        }

        override suspend fun copyFile(
            authHeader: String,
            fileId: String,
            fields: String,
            body: RequestBody,
        ): Response<ResponseBody> =
            Response.success("{}".toResponseBody("application/json".toMediaType()))
    }

    @Test
    fun syncEngine_executesAtomicBatchUpdate_marksSynced_andClearsQueue() = runTest {
        val dao = db.dao()
        val sheets = FakeSheetsApi(
            biltiRows = mutableListOf(biltiHeaders),
            lineRows = mutableListOf(lineHeaders),
        )
        val engine = FarmerBookSyncEngine(dao, GoogleSheetWriter(FakeDriveApi(), sheets))
        val b = sampleBilti("b-sync-1")
        val (h, ls) = BiltiEntityMapper.toEntityPair("sub1", b, SyncStatuses.PENDING)
        dao.saveBiltiWithLines(h, ls)
        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = "q1",
                ownerSub = "sub1",
                entityId = b.biltiId,
                operation = QueueOperations.CREATE,
                baseRev = 0,
                targetRev = 1,
                payloadJson = BiltiEntityMapper.biltiToJson(b),
            )
        )

        val res = engine.runDataSync("sub1", "tok", "sheet1")
        assertTrue(res is SyncRunResult.Completed)
        val done = res as SyncRunResult.Completed
        assertEquals(1, done.syncedBiltis)
        assertEquals(0, done.conflicts)
        assertEquals(0, done.failed)
        assertEquals(1, sheets.capturedBatchBodies.size)
        assertEquals(SyncStatuses.SYNCED, dao.getBilti("sub1", "b-sync-1")?.syncStatus)
        assertTrue(dao.getSyncQueue("sub1").isEmpty())
    }

    @Test
    fun timeoutRetry_checksLiveIdFirst_zeroDuplicateRows() = runTest {
        val dao = db.dao()
        val sheets = FakeSheetsApi(
            biltiRows = mutableListOf(biltiHeaders),
            lineRows = mutableListOf(lineHeaders),
            failFirstBatchWithIo = true,
        )
        val engine = FarmerBookSyncEngine(dao, GoogleSheetWriter(FakeDriveApi(), sheets))
        val b = sampleBilti("b-dup-check")
        val (h, ls) = BiltiEntityMapper.toEntityPair("sub1", b, SyncStatuses.PENDING)
        dao.saveBiltiWithLines(h, ls)
        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = "q-dup",
                ownerSub = "sub1",
                entityId = b.biltiId,
                operation = QueueOperations.CREATE,
                baseRev = 0,
                targetRev = 1,
                payloadJson = BiltiEntityMapper.biltiToJson(b),
            )
        )

        // First attempt times out after server actually wrote the row
        val first = engine.runDataSync("sub1", "tok", "sheet1") as SyncRunResult.Completed
        assertEquals(1, first.failed)
        assertEquals(SyncStatuses.FAILED, dao.getBilti("sub1", b.biltiId)?.syncStatus)

        // Simulate row already existing in Sheet before retry
        sheets.biltiRows += listOf(b.biltiId, "02/04/2026", "Kisan Mandi", "North Bag", "", "", "", "10", "50", "", "", "ok", "CHALU", "1", "")
        sheets.lineRows += listOf("${b.biltiId}-l1", b.biltiId, "1", "Tamatar", "VARIETY", "", "10", "50", "", "KG", "", "CHALU", "1")
        dao.resetFailedSyncItems("sub1")

        val second = engine.runDataSync("sub1", "tok", "sheet1") as SyncRunResult.Completed
        assertEquals(1, second.syncedBiltis)
        // NO second batchUpdate sent because ID already existed in Sheet!
        assertEquals(1, sheets.capturedBatchBodies.size)
        assertEquals(SyncStatuses.SYNCED, dao.getBilti("sub1", b.biltiId)?.syncStatus)
        assertTrue(dao.getSyncQueue("sub1").isEmpty())
    }

    @Test
    fun revMismatch_marksConflictWithRemoteSnapshot_noSilentOverwrite() = runTest {
        val dao = db.dao()
        val sheets = FakeSheetsApi(
            biltiRows = mutableListOf(
                biltiHeaders,
                listOf("b-conf", "02/04/2026", "Kisan Mandi", "North Bag", "", "", "", "10", "50", "2000", "", "SHEET-EDIT", "CHALU", "3", ""),
            ),
            lineRows = mutableListOf(
                lineHeaders,
                listOf("b-conf-l1", "b-conf", "1", "Tamatar", "VARIETY", "", "10", "50", "40", "KG", "2000", "CHALU", "3"),
            ),
        )
        val engine = FarmerBookSyncEngine(dao, GoogleSheetWriter(FakeDriveApi(), sheets))
        val local = sampleBilti("b-conf", rev = 2, note = "PHONE-EDIT")
        val (h, ls) = BiltiEntityMapper.toEntityPair("sub1", local, SyncStatuses.PENDING)
        dao.saveBiltiWithLines(h, ls)
        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = "q-conf",
                ownerSub = "sub1",
                entityId = "b-conf",
                operation = QueueOperations.UPDATE,
                baseRev = 1, // Outdated base rev vs Sheet rev 3!
                targetRev = 2,
                payloadJson = BiltiEntityMapper.biltiToJson(local),
            )
        )

        val res = engine.runDataSync("sub1", "tok", "sheet1") as SyncRunResult.Completed
        assertEquals(1, res.conflicts)
        assertEquals(0, sheets.capturedBatchBodies.size) // NEVER overwrote Sheet!
        val queued = dao.getSyncItem("sub1", "q-conf")
        assertNotNull(queued)
        assertEquals(SyncStatuses.CONFLICT, queued?.status)
        assertEquals(3, queued?.remoteRev)
        assertTrue(queued?.remoteSnapshotJson?.contains("SHEET-EDIT") == true)
    }

    @Test
    fun photoFailureIsDecoupled_biltiRemainsSynced_andSuccessfulUploadWritesPhotoLink() = runTest {
        val dao = db.dao()
        val tempPhoto = File(context.cacheDir, "test_bilti_photo.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        try {
            val b = sampleBilti("b-photo-1")
            val (h, ls) = BiltiEntityMapper.toEntityPair("sub1", b, SyncStatuses.SYNCED, localPhotoPath = tempPhoto.absolutePath, photoUploadStatus = PhotoStatuses.PENDING)
            dao.saveBiltiWithLines(h, ls)
            dao.upsertPhotoItem(
                PhotoQueueEntity(
                    photoId = "p1",
                    ownerSub = "sub1",
                    biltiId = b.biltiId,
                    localPath = tempPhoto.absolutePath,
                    status = PhotoStatuses.PENDING,
                )
            )

            // 1. Photo fails with 500 -> Bilti stays SYNCED!
            val failDrive = FakeDriveApi(uploadCode = 500)
            val sheets = FakeSheetsApi(
                biltiRows = mutableListOf(
                    biltiHeaders,
                    listOf(b.biltiId, "02/04/2026", "Kisan Mandi", "North Bag", "", "", "", "10", "50", "", "", "ok", "CHALU", "1", ""),
                ),
                lineRows = mutableListOf(lineHeaders),
            )
            val failEngine = FarmerBookSyncEngine(dao, GoogleSheetWriter(failDrive, sheets))
            val failRes = failEngine.runPhotoSync("sub1", "tok", "sheet1", "folder1") as SyncRunResult.Completed
            assertEquals(1, failRes.failed)
            assertEquals(SyncStatuses.SYNCED, dao.getBilti("sub1", b.biltiId)?.syncStatus)
            assertEquals(PhotoStatuses.FAILED, dao.getBilti("sub1", b.biltiId)?.photoUploadStatus)

            // 2. Retry succeeds -> writes Photo Link back to Sheet as stringValue
            dao.resetFailedPhotoItems("sub1")
            val okDrive = FakeDriveApi(uploadCode = 200, uploadedWebLink = "https://drive.google.com/file/d/ok/view")
            val okEngine = FarmerBookSyncEngine(dao, GoogleSheetWriter(okDrive, sheets))
            val okRes = okEngine.runPhotoSync("sub1", "tok", "sheet1", "folder1") as SyncRunResult.Completed
            assertEquals(1, okRes.uploadedPhotos)
            assertEquals(PhotoStatuses.UPLOADED, dao.getBilti("sub1", b.biltiId)?.photoUploadStatus)
            assertTrue(sheets.capturedBatchBodies.last().contains("\"stringValue\":\"https://drive.google.com/file/d/ok/view\""))
        } finally {
            tempPhoto.delete()
        }
    }

    @Test
    fun photoProcessor_capsMaxDimensionAt1600_neverUpscalesSmallerPhotos() {
        assertEquals(1600 to 1200, PhotoProcessor.computeScaledSize(4000, 3000, 1600))
        assertEquals(900 to 1600, PhotoProcessor.computeScaledSize(1800, 3200, 1600))
        assertEquals(800 to 600, PhotoProcessor.computeScaledSize(800, 600, 1600))
    }

    @Test
    fun wipeAccount_andDemoIsolation_neverLeakToRoomQueue() = runTest {
        val dao = db.dao()
        val app = context as Application
        val vm = FarmerBookViewModel(app)
        vm.startDemo()
        vm.saveBilti(sampleBilti("demo-should-never-queue"), R.string.form_saved_demo)

        val realRepo = RealSheetRepository(context)
        assertEquals(0, realRepo.countPendingItems("demo"))
        assertEquals(0, realRepo.countPendingItems(""))

        // Account wipe clears all persisted records for that ownerSub
        val (h, ls) = BiltiEntityMapper.toEntityPair("sub-wipe", sampleBilti("w-1"), SyncStatuses.PENDING)
        dao.saveBiltiWithLines(h, ls)
        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = "qw",
                ownerSub = "sub-wipe",
                entityId = "w-1",
                operation = QueueOperations.CREATE,
                baseRev = 0,
                targetRev = 1,
                payloadJson = BiltiEntityMapper.biltiToJson(sampleBilti("w-1")),
            )
        )
        dao.clearAccountData("sub-wipe")
        assertTrue(dao.getSyncQueue("sub-wipe").isEmpty())
        assertEquals(null, dao.getBilti("sub-wipe", "w-1"))
    }

    @Test
    fun logoutWarningCount_includesPendingEntriesAndPhotos() = runTest {
        val dao = db.dao()
        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = "q-log",
                ownerSub = "sub-out",
                entityId = "b-out",
                operation = QueueOperations.CREATE,
                baseRev = 0,
                targetRev = 1,
                payloadJson = BiltiEntityMapper.biltiToJson(sampleBilti("b-out")),
            )
        )
        dao.upsertPhotoItem(
            PhotoQueueEntity(
                photoId = "p-out",
                ownerSub = "sub-out",
                biltiId = "b-out",
                localPath = "/tmp/none.jpg",
                status = PhotoStatuses.PENDING,
            )
        )
        assertEquals(1, dao.getSyncQueue("sub-out").size)
        assertEquals(1, dao.countPendingPhotos("sub-out"))
        assertFalse(dao.getSyncQueue("sub-out").size + dao.countPendingPhotos("sub-out") == 0)
    }
}
