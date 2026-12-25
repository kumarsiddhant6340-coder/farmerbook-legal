package `in`.farmerbook.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import `in`.farmerbook.app.data.demo.DemoRepository
import `in`.farmerbook.app.data.google.GoogleDriveRestApi
import `in`.farmerbook.app.data.google.GoogleSheetWriter
import `in`.farmerbook.app.data.google.GoogleSheetsRestApi
import `in`.farmerbook.app.data.local.EntityTypes
import `in`.farmerbook.app.data.local.FarmerBookDatabase
import `in`.farmerbook.app.data.local.Phase5EntityMapper
import `in`.farmerbook.app.data.local.PhotoQueueEntity
import `in`.farmerbook.app.data.local.PhotoStatuses
import `in`.farmerbook.app.data.local.PhotoTypes
import `in`.farmerbook.app.data.local.QueueOperations
import `in`.farmerbook.app.data.local.SyncQueueEntity
import `in`.farmerbook.app.data.local.SyncStatuses
import `in`.farmerbook.app.data.preferences.AppPreferences
import `in`.farmerbook.app.data.sync.FarmerBookSyncEngine
import `in`.farmerbook.app.data.sync.RealSheetRepository
import `in`.farmerbook.app.domain.DefaultMasterLists
import `in`.farmerbook.app.domain.KharchaCalculator
import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.KharchaType
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.SheetRowWriter
import `in`.farmerbook.app.domain.SheetSchema
import `in`.farmerbook.app.domain.SheetTabState
import `in`.farmerbook.app.domain.StockEntry
import `in`.farmerbook.app.domain.StockFifoCalculator
import `in`.farmerbook.app.domain.StockHealth
import `in`.farmerbook.app.domain.StockType
import `in`.farmerbook.app.domain.StockUnit
import `in`.farmerbook.app.ui.viewmodel.FarmerBookViewModel
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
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
import org.junit.Assert.assertNull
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
class FarmerBookPhase5Test {

    private lateinit var context: Context
    private lateinit var db: FarmerBookDatabase

    private val kharchaHeaders = listOf("ID", "Dinak", "Farm", "Tarah", "Bhag", "Vivaran", "Rakam", "Bill Link", "Haalat", "Rev", "Badla Kab")
    private val stockHeaders = listOf("ID", "Dinak", "Farm", "Naam", "Tarah", "Matra", "Unit", "Rate", "Vivaran", "Haalat", "Rev", "Badla Kab")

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

    @Test
    fun exactUserScenario_fifoAndKharchaShesh_matchesToRupee() {
        val day1 = LocalDate.of(2026, 4, 1)
        val day2 = LocalDate.of(2026, 4, 2)
        val day3 = LocalDate.of(2026, 4, 3)

        val stocks = listOf(
            StockEntry("s1", day1, "Purva Farm", "Urea", StockType.AAYA, BigDecimal("10"), StockUnit.KG, BigDecimal("100")),
            StockEntry("s2", day2, "Purva Farm", "Urea", StockType.AAYA, BigDecimal("10"), StockUnit.KG, BigDecimal("120")),
            StockEntry("s3", day3, "Purva Farm", "Urea", StockType.LAGA, BigDecimal("15"), StockUnit.KG, null),
        )
        val balances = StockFifoCalculator.calculateBalances(stocks)
        assertEquals(1, balances.size)
        val bal = balances.first()
        assertEquals(0, bal.lagaValue!!.compareTo(BigDecimal("1600")))
        assertEquals(0, bal.bachaQty.compareTo(BigDecimal("5")))
        assertEquals(0, bal.bachaValue!!.compareTo(BigDecimal("600")))

        val manualKharchas = listOf(
            KharchaEntry("k1", day3, "Purva Farm", KharchaType.KHARCHA, "Mazdoori", "Mazdoor", BigDecimal("500")),
            KharchaEntry("k2", day3, "Purva Farm", KharchaType.PARAPTI, "Anya", "Nagad jama", BigDecimal("5000")),
        )
        val summary = KharchaCalculator.summarize(manualKharchas, balances)
        assertEquals(0, summary.totalKharcha.compareTo(BigDecimal("2100")))
        assertEquals(0, summary.totalParapti.compareTo(BigDecimal("5000")))
        assertEquals(0, summary.shesh.compareTo(BigDecimal("2900")))
        assertEquals(1, summary.autoStockRows.size)
        assertTrue(summary.autoStockRows.first().isFromStock)
        assertTrue(summary.autoStockRows.first().vivaran.contains("[stock se]"))
    }

    @Test
    fun unitConversion_massAndVolumeConvert_discreteUnitsNeverMix() {
        val vol = StockFifoCalculator.addCompatible(BigDecimal("1"), StockUnit.LTR, BigDecimal("500"), StockUnit.ML)
        assertNotNull(vol)
        assertEquals(StockUnit.LTR, vol!!.displayUnit)
        assertEquals(0, vol.amount.compareTo(BigDecimal("1.5")))

        val mass = StockFifoCalculator.addCompatible(BigDecimal("2"), StockUnit.KG, BigDecimal("500"), StockUnit.GRAM)
        assertNotNull(mass)
        assertEquals(0, mass!!.amount.compareTo(BigDecimal("2.5")))

        assertNull(StockFifoCalculator.addCompatible(BigDecimal("1"), StockUnit.PACKET, BigDecimal("1"), StockUnit.KG))
        assertNull(StockFifoCalculator.addCompatible(BigDecimal("1"), StockUnit.BORI, BigDecimal("1"), StockUnit.PIECE))
        assertNull(StockFifoCalculator.addCompatible(BigDecimal("1"), StockUnit.DABBA, BigDecimal("1"), StockUnit.LTR))
    }

    @Test
    fun blankAayaRate_staysNullNeverZero_andWritesEmptyCellInSheet() {
        val d = LocalDate.of(2026, 4, 5)
        val stocks = listOf(
            StockEntry("u1", d, "Farm A", "DAP", StockType.AAYA, BigDecimal("5"), StockUnit.BORI, rate = null),
            StockEntry("u2", d, "Farm A", "DAP", StockType.LAGA, BigDecimal("2"), StockUnit.BORI, rate = null),
        )
        val bal = StockFifoCalculator.calculateBalances(stocks).first()
        assertNull(bal.lagaValue)
        assertNull(bal.bachaValue)
        assertTrue(bal.hasUnknownCost)

        val tab = SheetTabState(26, stockHeaders, emptyMap())
        val json = SheetRowWriter.buildAtomicStockBatchUpdateJson(
            entry = stocks.first(),
            targetRev = 1,
            isCreate = true,
            operationLabel = QueueOperations.CREATE,
            oldSummaryText = "",
            newSummaryText = SheetRowWriter.summarizeStockForLog(stocks.first()),
            newSuchiItems = emptyList(),
            stockTab = tab,
            badlavTab = null,
            suchiTab = null,
            existingSuchiKeys = emptySet(),
        )!!
        // Rate column index 7 must be empty object {}, NEVER numberValue 0
        val rowValues = JSONObject(json)
            .getJSONArray("requests")
            .getJSONObject(0)
            .getJSONObject("appendCells")
            .getJSONArray("rows")
            .getJSONObject(0)
            .getJSONArray("values")
        val rateCell = rowValues.getJSONObject(7).getJSONObject("userEnteredValue")
        assertFalse(rateCell.has("numberValue"))
        assertEquals(0, rateCell.length())
    }

    @Test
    fun backdatedEdit_recalculatesFifo_andSurfacesNegativeBalance() {
        val d1 = LocalDate.of(2026, 4, 1)
        val d2 = LocalDate.of(2026, 4, 5)
        // Past AAYA reduced from 10 to 4 -> LAGA 6 becomes negative (-2)
        val stocks = listOf(
            StockEntry("b1", d1, "Farm A", "Spray", StockType.AAYA, BigDecimal("4"), StockUnit.LTR, BigDecimal("500")),
            StockEntry("b2", d2, "Farm A", "Spray", StockType.LAGA, BigDecimal("6"), StockUnit.LTR, null),
        )
        val bal = StockFifoCalculator.calculateBalances(stocks).first()
        assertTrue(bal.isNegative)
        assertEquals(0, bal.bachaQty.compareTo(BigDecimal("-2")))
        assertEquals(StockHealth.KHATAM, bal.health)
    }

    @Test
    fun validateNewLaga_blocksExcess_andExcludesEditedEntryItself() {
        val d = LocalDate.of(2026, 4, 1)
        val existing = listOf(
            StockEntry("v1", d, "Farm A", "Urea", StockType.AAYA, BigDecimal("10"), StockUnit.KG, BigDecimal("100")),
            StockEntry("v2", d, "Farm A", "Urea", StockType.LAGA, BigDecimal("7"), StockUnit.KG, null),
        )
        // New LAGA 4 exceeds remaining 3 -> blocked
        val tooMuch = StockEntry("v3", d, "Farm A", "Urea", StockType.LAGA, BigDecimal("4"), StockUnit.KG, null)
        val resNew = StockFifoCalculator.validateNewLaga(existing, tooMuch)
        assertFalse(resNew.isAllowed)
        assertEquals(0, resNew.availableDisplayQty.compareTo(BigDecimal("3")))

        // Editing v2 from 7 -> 9 is allowed because v2 itself is excluded!
        val editV2 = StockEntry("v2", d, "Farm A", "Urea", StockType.LAGA, BigDecimal("9"), StockUnit.KG, null)
        assertTrue(StockFifoCalculator.validateNewLaga(existing, editV2, excludeEntryId = "v2").isAllowed)
    }

    @Test
    fun virtualStockSeRow_neverWrittenToSheetKharchaTab() {
        val auto = KharchaEntry(
            id = "stock-auto-1",
            dinak = LocalDate.of(2026, 4, 3),
            farm = "Purva Farm",
            tarah = KharchaType.KHARCHA,
            bhag = DefaultMasterLists.DAWA_KHAD_BHAG,
            vivaran = "Urea [stock se]",
            rakam = BigDecimal("1600"),
            isFromStock = true,
        )
        val tab = SheetTabState(25, kharchaHeaders, emptyMap())
        val result = SheetRowWriter.buildAtomicKharchaBatchUpdateJson(
            entry = auto,
            targetRev = 1,
            isCreate = true,
            operationLabel = QueueOperations.CREATE,
            oldSummaryText = "",
            newSummaryText = "",
            newSuchiItems = emptyList(),
            kharchaTab = tab,
            badlavTab = null,
            suchiTab = null,
            existingSuchiKeys = emptySet(),
        )
        assertNull(result)
    }

    @Test
    fun customPerMedicineThreshold_controlsKamTheekKhatam_andNotifDefaultsOff() {
        val d = LocalDate.of(2026, 4, 1)
        val stocks = listOf(
            StockEntry("t1", d, "Purva Farm", "Urea", StockType.AAYA, BigDecimal("10"), StockUnit.KG, BigDecimal("100")),
            StockEntry("t2", d, "Purva Farm", "Urea", StockType.LAGA, BigDecimal("5"), StockUnit.KG, null),
        )
        val key = StockFifoCalculator.groupKey("Purva Farm", "Urea", StockUnit.KG.family)
        // Default 20% of 10 = 2 kg -> remaining 5 kg is THEEK
        assertEquals(StockHealth.THEEK, StockFifoCalculator.calculateBalances(stocks).first().health)
        // Custom limit 6 kg -> remaining 5 kg is KAM!
        val balCustom = StockFifoCalculator.calculateBalances(stocks, mapOf(key to BigDecimal("6000"))).first()
        assertEquals(StockHealth.KAM, balCustom.health)
        assertEquals(0, balCustom.lowStockThresholdBase!!.compareTo(BigDecimal("6000")))

        val prefs = AppPreferences(context)
        assertFalse(prefs.state.value.lowStockNotificationsEnabled)
    }

    @Test
    fun trashKharchaAndStock_neverEmitDeleteDimension() {
        val kh = KharchaEntry("k-trash", LocalDate.of(2026, 4, 3), "Purva Farm", KharchaType.KHARCHA, "Mazdoori", "ok", BigDecimal("300"), haalat = RecordStatus.KACHRA, rev = 2)
        val kRow = SheetRowWriter.parseTabState(25, listOf(kharchaHeaders, listOf("k-trash", "03/04/2026", "Purva Farm", "KHARCHA", "Mazdoori", "ok", "300", "", "CHALU", "1", "")), "ID")
        val kJson = SheetRowWriter.buildAtomicKharchaBatchUpdateJson(kh, 2, false, QueueOperations.TRASH, "old", "new", emptyList(), kRow, null, null, emptySet())!!
        assertFalse(kJson.contains("deleteDimension"))
        assertTrue(kJson.contains("\"stringValue\":\"KACHRA\""))

        val st = StockEntry("s-trash", LocalDate.of(2026, 4, 3), "Purva Farm", "Urea", StockType.AAYA, BigDecimal("5"), StockUnit.KG, BigDecimal("100"), haalat = RecordStatus.KACHRA, rev = 2)
        val sRow = SheetRowWriter.parseTabState(26, listOf(stockHeaders, listOf("s-trash", "03/04/2026", "Purva Farm", "Urea", "AAYA", "5", "kg", "100", "", "CHALU", "1", "")), "ID")
        val sJson = SheetRowWriter.buildAtomicStockBatchUpdateJson(st, 2, false, QueueOperations.TRASH, "old", "new", emptyList(), sRow, null, null, emptySet())!!
        assertFalse(sJson.contains("deleteDimension"))
        assertTrue(sJson.contains("\"stringValue\":\"KACHRA\""))
    }

    @Test
    fun roomMigration1To2_preservesQueuedPhase4BiltiData() {
        val dbName = "migration_v1_v2_test.db"
        context.deleteDatabase(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `sync_queue` (`queueId` TEXT NOT NULL, `ownerSub` TEXT NOT NULL, `entityId` TEXT NOT NULL, `operation` TEXT NOT NULL, `baseRev` INTEGER NOT NULL, `targetRev` INTEGER NOT NULL, `payloadJson` TEXT NOT NULL, `oldSnapshotJson` TEXT NOT NULL, `newSuchiJson` TEXT NOT NULL, `status` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `lastError` TEXT NOT NULL, `remoteSnapshotJson` TEXT NOT NULL, `remoteRev` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`queueId`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `photo_queue` (`photoId` TEXT NOT NULL, `ownerSub` TEXT NOT NULL, `biltiId` TEXT NOT NULL, `localPath` TEXT NOT NULL, `driveFileId` TEXT NOT NULL, `driveLink` TEXT NOT NULL, `status` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `lastError` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`photoId`))")
                        db.execSQL("INSERT INTO sync_queue VALUES ('q-v1','sub1','b-v1','CREATE',0,1,'{}','','','PENDING',0,'','',0,123)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                }).build()
        )
        val v1Db = helper.writableDatabase
        FarmerBookDatabase.MIGRATION_1_2.migrate(v1Db)
        v1Db.query("SELECT entityType, entityId FROM sync_queue WHERE queueId='q-v1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(EntityTypes.BILTI, c.getString(0))
            assertEquals("b-v1", c.getString(1))
        }
        v1Db.query("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('kharchas','stocks','stock_thresholds')").use { c ->
            assertEquals(3, c.count)
        }
        v1Db.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun demoMode_containsFakeKharchaAndStock_andNeverLeaksToRoom() = runTest {
        val demo = DemoRepository()
        assertTrue(demo.kharchas.value.isNotEmpty())
        assertTrue(demo.stocks.value.isNotEmpty())

        val vm = FarmerBookViewModel(context as Application)
        vm.startDemo()
        vm.saveKharchaWithPhoto(
            KharchaEntry("demo-kh-x", LocalDate.now(), "Purva Farm", KharchaType.KHARCHA, "Mazdoori", "test", BigDecimal("100")),
            null,
        )
        val realRepo = RealSheetRepository(context)
        assertEquals(0, realRepo.countPendingItems("demo"))
        assertEquals(0, realRepo.countPendingItems(""))
    }

    @Test
    fun billPhotoUpload_usesBillFolder_andWritesBillLinkToKharchaTab() = runTest {
        val dao = db.dao()
        val tempBill = File(context.cacheDir, "test_bill.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        var capturedUploadQuery = ""
        val capturedBatches = mutableListOf<String>()
        try {
            val kh = KharchaEntry("kh-bill-1", LocalDate.of(2026, 4, 3), "Purva Farm", KharchaType.KHARCHA, "Mazdoori", "Bill", BigDecimal("500"))
            dao.upsertKharcha(Phase5EntityMapper.toKharchaEntity("sub1", kh, SyncStatuses.SYNCED, tempBill.absolutePath, PhotoStatuses.PENDING))
            dao.upsertPhotoItem(PhotoQueueEntity("pb-1", "sub1", kh.id, tempBill.absolutePath, status = PhotoStatuses.PENDING, photoType = PhotoTypes.BILL))

            val fakeDrive = object : GoogleDriveRestApi {
                override suspend fun listFiles(authHeader: String, query: String, fields: String, spaces: String, pageSize: Int): Response<ResponseBody> {
                    capturedUploadQuery = query
                    return Response.success("""{"files":[]}""".toResponseBody("application/json".toMediaType()))
                }
                override suspend fun getFile(authHeader: String, fileId: String, fields: String) = Response.success("{}".toResponseBody("application/json".toMediaType()))
                override suspend fun createFile(authHeader: String, fields: String, body: RequestBody) = Response.success("{}".toResponseBody("application/json".toMediaType()))
                override suspend fun updateFileMetadata(authHeader: String, fileId: String, fields: String, body: RequestBody) = Response.success("{}".toResponseBody("application/json".toMediaType()))
                override suspend fun uploadMultipartFile(authHeader: String, uploadType: String, fields: String, body: RequestBody) =
                    Response.success("""{"id":"bill-drv-1","webViewLink":"https://drive.google.com/file/d/bill-drv-1/view"}""".toResponseBody("application/json".toMediaType()))
                override suspend fun copyFile(authHeader: String, fileId: String, fields: String, body: RequestBody) =
                    Response.success("{}".toResponseBody("application/json".toMediaType()))
            }

            val fakeSheets = object : GoogleSheetsRestApi {
                override suspend fun createSpreadsheet(authHeader: String, body: RequestBody) = Response.success("{}".toResponseBody("application/json".toMediaType()))
                override suspend fun getSpreadsheetMetadata(authHeader: String, spreadsheetId: String, fields: String): Response<ResponseBody> {
                    val sheets = JSONArray()
                        .put(JSONObject().put("properties", JSONObject().put("sheetId", 10).put("title", SheetSchema.TAB_BILTI)))
                        .put(JSONObject().put("properties", JSONObject().put("sheetId", 20).put("title", SheetSchema.TAB_BILTI_LINE)))
                        .put(JSONObject().put("properties", JSONObject().put("sheetId", 25).put("title", SheetSchema.TAB_KHARCHA)))
                    return Response.success(JSONObject().put("sheets", sheets).toString().toResponseBody("application/json".toMediaType()))
                }
                override suspend fun batchGetValues(authHeader: String, spreadsheetId: String, ranges: List<String>, valueRenderOption: String, dateTimeRenderOption: String): Response<ResponseBody> {
                    val kRows = JSONArray()
                        .put(JSONArray(kharchaHeaders))
                        .put(JSONArray(listOf("kh-bill-1", "03/04/2026", "Purva Farm", "KHARCHA", "Mazdoori", "Bill", "500", "", "CHALU", "1", "")))
                    val vr = JSONArray()
                        .put(JSONObject().put("values", JSONArray()))
                        .put(JSONObject().put("values", JSONArray()))
                        .put(JSONObject().put("values", kRows))
                        .put(JSONObject().put("values", JSONArray()))
                        .put(JSONObject().put("values", JSONArray()))
                        .put(JSONObject().put("values", JSONArray()))
                    return Response.success(JSONObject().put("valueRanges", vr).toString().toResponseBody("application/json".toMediaType()))
                }
                override suspend fun batchUpdate(authHeader: String, spreadsheetId: String, body: RequestBody): Response<ResponseBody> {
                    val buf = Buffer()
                    body.writeTo(buf)
                    capturedBatches += buf.readUtf8()
                    return Response.success("{}".toResponseBody("application/json".toMediaType()))
                }
            }

            val engine = FarmerBookSyncEngine(dao, GoogleSheetWriter(fakeDrive, fakeSheets))
            val res = engine.runPhotoSync("sub1", "tok", "sheet1", biltiFolderId = "f-bilti", billFolderId = "f-bill")
            assertTrue(res is `in`.farmerbook.app.data.sync.SyncRunResult.Completed)
            assertTrue(capturedUploadQuery.contains("farmerbook_bill_id"))
            assertTrue(capturedBatches.single().contains("https://drive.google.com/file/d/bill-drv-1/view"))
            assertEquals(PhotoStatuses.UPLOADED, dao.getKharcha("sub1", "kh-bill-1")?.photoUploadStatus)
        } finally {
            tempBill.delete()
        }
    }
}
