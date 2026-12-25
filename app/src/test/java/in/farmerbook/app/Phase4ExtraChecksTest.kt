package `in`.farmerbook.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import `in`.farmerbook.app.data.google.GoogleDriveRestApi
import `in`.farmerbook.app.data.google.GoogleSheetWriter
import `in`.farmerbook.app.data.google.GoogleSheetsRestApi
import `in`.farmerbook.app.data.local.BiltiEntityMapper
import `in`.farmerbook.app.data.local.FarmerBookDatabase
import `in`.farmerbook.app.data.local.QueueOperations
import `in`.farmerbook.app.data.local.SyncQueueEntity
import `in`.farmerbook.app.data.local.SyncStatuses
import `in`.farmerbook.app.data.sync.FarmerBookSyncEngine
import `in`.farmerbook.app.data.sync.RealSheetRepository
import `in`.farmerbook.app.data.sync.SyncRunResult
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiCalculator
import `in`.farmerbook.app.domain.BiltiLine
import `in`.farmerbook.app.domain.LineType
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RateUnit
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.SheetSchema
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.system.measureNanoTime

/**
 * Covers the 3 Phase 4 follow-up checks requested before Phase 5:
 * (a) 3,000 biltis performance benchmark (list, search, Hisab reports) with real ms timing.
 * (b) Two phones using the same Gmail: both create new biltis -> both land in Sheet, none lost.
 * (c) Conflict "Mera rakho": Sheet's old value is preserved in Badlav Log!
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4ExtraChecksTest {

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
    private val badlavHeaders = listOf("Samay", "Kahan", "ID", "Kya", "Purana", "Naya")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        runCatching {
            androidx.work.WorkManager.initialize(
                context,
                androidx.work.Configuration.Builder().build(),
            )
        }
        db = Room.inMemoryDatabaseBuilder(context, FarmerBookDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun makeBilti(id: String, rev: Int, note: String, party: String = "Kisan Mandi", date: LocalDate = LocalDate.of(2026, 4, 2)) = Bilti(
        biltiId = id,
        dinak = date,
        party = party,
        farm = "Purva Farm",
        biltiNo = id,
        note = note,
        parapat = BigDecimal("500"),
        haalat = RecordStatus.CHALU,
        rev = rev,
        lines = listOf(
            BiltiLine(
                lineId = "$id-l1",
                biltiId = id,
                order = 1,
                maal = "Tamatar",
                prakar = LineType.VARIETY,
                peti = BigDecimal("20"),
                wajan = BigDecimal("400"),
                rate = BigDecimal("25"),
                rateUnit = RateUnit.KG,
                rakam = BigDecimal("10000"),
                rev = rev,
            )
        ),
    )

    private class SharedFakeSheetsApi(
        val biltiRows: MutableList<List<String>>,
        val lineRows: MutableList<List<String>>,
        val badlavRows: MutableList<List<String>> = mutableListOf(),
    ) : GoogleSheetsRestApi {
        val capturedBatchBodies = mutableListOf<String>()

        override suspend fun createSpreadsheet(authHeader: String, body: RequestBody): Response<ResponseBody> =
            Response.success("{}".toResponseBody("application/json".toMediaType()))

        override suspend fun getSpreadsheetMetadata(authHeader: String, spreadsheetId: String, fields: String): Response<ResponseBody> {
            val sheets = JSONArray().apply {
                put(meta(10, SheetSchema.TAB_BILTI))
                put(meta(20, SheetSchema.TAB_BILTI_LINE))
                put(meta(25, SheetSchema.TAB_KHARCHA))
                put(meta(26, SheetSchema.TAB_STOCK))
                put(meta(30, SheetSchema.TAB_BADLAV_LOG))
                put(meta(40, SheetSchema.TAB_SUCHI))
            }
            return Response.success(JSONObject().put("sheets", sheets).toString().toResponseBody("application/json".toMediaType()))
        }

        override suspend fun batchGetValues(
            authHeader: String,
            spreadsheetId: String,
            ranges: List<String>,
            valueRenderOption: String,
            dateTimeRenderOption: String,
        ): Response<ResponseBody> {
            val vr = JSONArray().apply {
                put(JSONObject().put("values", toJson(biltiRows)))
                put(JSONObject().put("values", toJson(lineRows)))
                put(JSONObject().put("values", JSONArray()))
                put(JSONObject().put("values", JSONArray()))
                put(JSONObject().put("values", JSONArray()))
                put(JSONObject().put("values", toJson(badlavRows)))
            }
            return Response.success(JSONObject().put("valueRanges", vr).toString().toResponseBody("application/json".toMediaType()))
        }

        override suspend fun batchUpdate(authHeader: String, spreadsheetId: String, body: RequestBody): Response<ResponseBody> {
            val buf = Buffer()
            body.writeTo(buf)
            val raw = buf.readUtf8()
            capturedBatchBodies += raw
            // Apply appendCells for Bilti & Line so Phone 2 sees Phone 1's row!
            val reqs = JSONObject(raw).getJSONArray("requests")
            for (i in 0 until reqs.length()) {
                val r = reqs.getJSONObject(i)
                if (r.has("appendCells")) {
                    val ac = r.getJSONObject("appendCells")
                    val sid = ac.getInt("sheetId")
                    val rows = ac.getJSONArray("rows")
                    for (j in 0 until rows.length()) {
                        val vals = rows.getJSONObject(j).getJSONArray("values")
                        val rowList = List(vals.length()) { c ->
                            val ue = vals.getJSONObject(c).optJSONObject("userEnteredValue")
                            when {
                                ue == null -> ""
                                ue.has("stringValue") -> ue.getString("stringValue")
                                ue.has("numberValue") -> ue.get("numberValue").toString()
                                else -> ""
                            }
                        }
                        when (sid) {
                            10 -> biltiRows += rowList
                            20 -> lineRows += rowList
                            30 -> badlavRows += rowList
                        }
                    }
                }
            }
            return Response.success("{}".toResponseBody("application/json".toMediaType()))
        }

        private fun meta(id: Int, title: String) =
            JSONObject().put("properties", JSONObject().put("sheetId", id).put("title", title))

        private fun toJson(rows: List<List<String>>) = JSONArray().apply {
            rows.forEach { r -> put(JSONArray().apply { r.forEach { put(it) } }) }
        }
    }

    private object NoOpDriveApi : GoogleDriveRestApi {
        override suspend fun listFiles(authHeader: String, query: String, fields: String, spaces: String, pageSize: Int) =
            Response.success("""{"files":[]}""".toResponseBody("application/json".toMediaType()))
        override suspend fun getFile(authHeader: String, fileId: String, fields: String) =
            Response.success("{}".toResponseBody("application/json".toMediaType()))
        override suspend fun createFile(authHeader: String, fields: String, body: RequestBody) =
            Response.success("{}".toResponseBody("application/json".toMediaType()))
        override suspend fun updateFileMetadata(authHeader: String, fileId: String, fields: String, body: RequestBody) =
            Response.success("{}".toResponseBody("application/json".toMediaType()))
        override suspend fun uploadMultipartFile(authHeader: String, uploadType: String, fields: String, body: RequestBody) =
            Response.success("{}".toResponseBody("application/json".toMediaType()))
        override suspend fun copyFile(authHeader: String, fileId: String, fields: String, body: RequestBody) =
            Response.success("{}".toResponseBody("application/json".toMediaType()))
    }

    @Test
    fun checkA_performance_3000Biltis_listSearchAndHisab() {
        val baseDate = LocalDate.of(2026, 4, 1)
        val parties = (1..20).map { "Party $it" }
        val farms = listOf("Purva Farm", "Dakshin Bagh", "Nadi Kinare", "Uttar Plot")
        val maals = listOf("Baigan", "Tamatar", "Amrud", "Mircha", "Lauki", "Aloo")

        val biltis = (1..3000).map { i ->
            Bilti(
                biltiId = "perf-$i",
                dinak = baseDate.plusDays((i % 180).toLong()),
                party = parties[i % parties.size],
                farm = farms[i % farms.size],
                biltiNo = "$i",
                parapat = if (i % 3 == 0) BigDecimal("15000") else BigDecimal("5000"),
                lines = listOf(
                    BiltiLine("perf-$i-l1", "perf-$i", 1, maals[i % maals.size], LineType.VARIETY, "", BigDecimal("30"), BigDecimal("600"), BigDecimal("22"), RateUnit.KG, BigDecimal("13200")),
                    BiltiLine("perf-$i-l2", "perf-$i", 2, maals[(i + 1) % maals.size], LineType.CHHAT, "", BigDecimal("5"), BigDecimal("75"), BigDecimal("40"), RateUnit.PETI, BigDecimal("200")),
                ),
            )
        }

        val summaryMs = measureNanoTime {
            val summaries = biltis.associate { it.biltiId to BiltiCalculator.summarizeBilti(it) }
            assertEquals(3000, summaries.size)
        } / 1_000_000.0

        val filterMs = measureNanoTime {
            val filtered = biltis.filter { it.haalat == RecordStatus.CHALU && it.farm == "Purva Farm" }
            assertEquals(750, filtered.size)
        } / 1_000_000.0

        val searchMs = measureNanoTime {
            val q = NameNormalizer.normalizeKey("Party 12")
            val found = biltis.filter {
                NameNormalizer.normalizeKey(it.party).contains(q) ||
                    NameNormalizer.normalizeKey(it.biltiNo).contains(q)
            }
            assertTrue(found.size >= 150)
        } / 1_000_000.0

        val hisabMs = measureNanoTime {
            val byParty = BiltiCalculator.reportByParty(biltis)
            val byFarm = BiltiCalculator.reportByFarm(biltis)
            val byMaal = BiltiCalculator.reportByMaal(biltis)
            val byDay = BiltiCalculator.reportByDay(biltis)
            val byMonth = BiltiCalculator.reportByMonth(biltis)
            assertEquals(20, byParty.size)
            assertEquals(4, byFarm.size)
            assertEquals(6, byMaal.size)
            assertEquals(180, byDay.size)
            assertTrue(byMonth.size >= 6)
        } / 1_000_000.0

        println("PERF_3000_BILTI summary_ms=%.2f list_filter_ms=%.2f search_ms=%.2f hisab_all5_ms=%.2f".format(summaryMs, filterMs, searchMs, hisabMs))
        assertTrue("Expected total 3000-bilti ops under 5000ms", (summaryMs + filterMs + searchMs + hisabMs) < 5000.0)
    }

    @Test
    fun checkB_twoPhones_sameGmail_bothNewBiltisSavedZeroOverwrites() = runTest {
        val db2 = Room.inMemoryDatabaseBuilder(context, FarmerBookDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val sharedSheet = SharedFakeSheetsApi(
                biltiRows = mutableListOf(biltiHeaders),
                lineRows = mutableListOf(lineHeaders),
                badlavRows = mutableListOf(badlavHeaders),
            )
            val writer = GoogleSheetWriter(NoOpDriveApi, sharedSheet)
            val phone1Engine = FarmerBookSyncEngine(db.dao(), writer)
            val phone2Engine = FarmerBookSyncEngine(db2.dao(), writer)

            val b1 = makeBilti("bilti-phone-1", rev = 1, note = "From Phone 1")
            val b2 = makeBilti("bilti-phone-2", rev = 1, note = "From Phone 2")

            val (h1, l1) = BiltiEntityMapper.toEntityPair("same-gmail", b1, SyncStatuses.PENDING)
            db.dao().saveBiltiWithLines(h1, l1)
            db.dao().upsertSyncItem(
                SyncQueueEntity("q1", "same-gmail", b1.biltiId, QueueOperations.CREATE, 0, 1, BiltiEntityMapper.biltiToJson(b1))
            )

            val (h2, l2) = BiltiEntityMapper.toEntityPair("same-gmail", b2, SyncStatuses.PENDING)
            db2.dao().saveBiltiWithLines(h2, l2)
            db2.dao().upsertSyncItem(
                SyncQueueEntity("q2", "same-gmail", b2.biltiId, QueueOperations.CREATE, 0, 1, BiltiEntityMapper.biltiToJson(b2))
            )

            val r1 = phone1Engine.runDataSync("same-gmail", "tok", "sheet1") as SyncRunResult.Completed
            val r2 = phone2Engine.runDataSync("same-gmail", "tok", "sheet1") as SyncRunResult.Completed

            assertEquals(1, r1.syncedBiltis)
            assertEquals(1, r2.syncedBiltis)
            val idsInSheet = sharedSheet.biltiRows.drop(1).map { it.first() }.toSet()
            assertEquals(setOf("bilti-phone-1", "bilti-phone-2"), idsInSheet)
            assertEquals(2, sharedSheet.lineRows.drop(1).size)
        } finally {
            db2.close()
        }
    }

    @Test
    fun checkC_conflictKeepLocal_preservesSheetOldValueInBadlavLog() = runTest {
        val dao = FarmerBookDatabase.getInstance(context).dao()
        val sub = "sub-conflict-log-test"
        dao.clearAccountData(sub)
        try {
            val sharedSheet = SharedFakeSheetsApi(
                biltiRows = mutableListOf(
                    biltiHeaders,
                    listOf("b-conf-log", "02/04/2026", "Kisan Mandi", "Purva Farm", "", "b-conf-log", "", "20", "400", "10000", "500", "SHEET-OLD-NOTE", "CHALU", "3", ""),
                ),
                lineRows = mutableListOf(
                    lineHeaders,
                    listOf("b-conf-log-l1", "b-conf-log", "1", "Tamatar", "VARIETY", "", "20", "400", "25", "KG", "10000", "CHALU", "3"),
                ),
                badlavRows = mutableListOf(badlavHeaders),
            )
            val engine = FarmerBookSyncEngine(dao, GoogleSheetWriter(NoOpDriveApi, sharedSheet))
            val local = makeBilti("b-conf-log", rev = 2, note = "PHONE-NEW-NOTE")
            val (h, ls) = BiltiEntityMapper.toEntityPair(sub, local, SyncStatuses.PENDING)
            dao.saveBiltiWithLines(h, ls)
            dao.upsertSyncItem(
                SyncQueueEntity(
                    queueId = "q-conf-log",
                    ownerSub = sub,
                    entityId = "b-conf-log",
                    operation = QueueOperations.UPDATE,
                    baseRev = 1, // Stale base rev vs Sheet rev 3!
                    targetRev = 2,
                    payloadJson = BiltiEntityMapper.biltiToJson(local),
                    oldSnapshotJson = BiltiEntityMapper.biltiToJson(makeBilti("b-conf-log", rev = 1, note = "ORIGINAL-REV1")),
                )
            )

            // 1. First sync detects conflict without overwriting Sheet
            val first = engine.runDataSync(sub, "tok", "sheet1") as SyncRunResult.Completed
            assertEquals(1, first.conflicts)
            assertEquals(0, sharedSheet.capturedBatchBodies.size)

            // 2. User taps "Mera rakho" -> repo MUST preserve Sheet's old snapshot as oldSnapshotJson!
            val repo = RealSheetRepository(context)
            repo.resolveConflictKeepLocal(sub, "q-conf-log")

            // 3. Retry sync -> Badlav Log MUST contain Sheet's old value AND user's new value!
            val second = engine.runDataSync(sub, "tok", "sheet1") as SyncRunResult.Completed
            assertEquals(1, second.syncedBiltis)
            assertEquals(1, sharedSheet.badlavRows.drop(1).size)
            val logRow = sharedSheet.badlavRows.last().joinToString(" | ")
            assertTrue("Expected Purana to contain SHEET-OLD-NOTE, got: $logRow", logRow.contains("SHEET-OLD-NOTE"))
            assertTrue("Expected Naya to contain PHONE-NEW-NOTE, got: $logRow", logRow.contains("PHONE-NEW-NOTE"))
        } finally {
            dao.clearAccountData(sub)
        }
    }
}
