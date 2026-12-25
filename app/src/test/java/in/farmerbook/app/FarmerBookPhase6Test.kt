package `in`.farmerbook.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `in`.farmerbook.app.data.demo.DemoRepository
import `in`.farmerbook.app.data.google.GoogleDriveRestApi
import `in`.farmerbook.app.data.google.GoogleSheetService
import `in`.farmerbook.app.data.google.GoogleSheetsRestApi
import `in`.farmerbook.app.data.google.SheetBackupResult
import `in`.farmerbook.app.data.pdf.FarmerBookPdfGenerator
import `in`.farmerbook.app.data.pdf.PdfReportBuilders
import `in`.farmerbook.app.data.preferences.AppLanguage
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiCalculator
import `in`.farmerbook.app.domain.BiltiLine
import `in`.farmerbook.app.domain.GroupReportRow
import `in`.farmerbook.app.domain.JaanchEngine
import `in`.farmerbook.app.domain.JaanchIssueType
import `in`.farmerbook.app.domain.KharchaCalculator
import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.KharchaType
import `in`.farmerbook.app.domain.LineType
import `in`.farmerbook.app.domain.RateUnit
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.StockEntry
import `in`.farmerbook.app.domain.StockFifoCalculator
import `in`.farmerbook.app.domain.StockType
import `in`.farmerbook.app.domain.StockUnit
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class FarmerBookPhase6Test {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun pdfTotals_biltiParchi_matchScreenTotals_andShowRateLine() {
        val labels = FarmerBookPdfGenerator.localizedLabels(context, AppLanguage.HINGLISH)
        val bilti = Bilti(
            biltiId = "b-pdf-1",
            dinak = LocalDate.of(2026, 5, 10),
            party = "राम ट्रेडर्स",
            farm = "Purva Farm",
            biltiNo = "101",
            parapat = BigDecimal("1000"),
            lines = listOf(
                BiltiLine("l1", "b-pdf-1", 1, "Baigan", LineType.VARIETY, "Round", BigDecimal("10"), BigDecimal("100"), BigDecimal("20"), RateUnit.KG, BigDecimal("2000")),
                BiltiLine("l2", "b-pdf-1", 2, "Baigan", LineType.CHHAT, "", BigDecimal("2"), BigDecimal("20"), BigDecimal("10"), RateUnit.KG, BigDecimal("200")),
            ),
        )
        val screenSummary = BiltiCalculator.summarizeBilti(bilti)
        val spec = PdfReportBuilders.buildBiltiParchi(
            bilti = bilti,
            businessName = "Kisan Mandi",
            businessLogoPath = "",
            isDemoMode = false,
            labels = labels,
            today = LocalDate.of(2026, 5, 10),
        )

        assertEquals(0, screenSummary.totalRakam.compareTo(spec.grandTotalAmount))
        assertEquals(0, screenSummary.parapat.compareTo(spec.secondaryTotalAmount))
        assertEquals(0, screenSummary.baaki.compareTo(spec.tertiaryTotalAmount))
        assertFalse(spec.isDemoWatermark)
        assertTrue(spec.rows.any { it.isAccentNote && it.cells.first().contains("Rate:") })
        // User-entered Devanagari party name preserved unchanged
        assertTrue(spec.subtitleLines.any { it.contains("राम ट्रेडर्स") })
    }

    @Test
    fun pdfTotals_partyAndFarmAndMaal_matchScreenTotals_andMaalHasNoVarietyOrChhat() {
        val labels = FarmerBookPdfGenerator.localizedLabels(context, AppLanguage.HINGLISH)
        val demo = DemoRepository()
        val activeBiltis = demo.biltis.value.filter { it.haalat == RecordStatus.CHALU }

        val partyRows = BiltiCalculator.reportByParty(activeBiltis)
        val partyScreenSum = partyRows.fold(BigDecimal.ZERO) { acc, r -> acc.add(r.totalRakam) }
        val partyPdf = PdfReportBuilders.buildGroupReport(
            title = labels.partyReportTitle,
            fileSlug = "party",
            rowsInput = partyRows,
            filterSummary = "Sab",
            businessName = "Demo Shop",
            businessLogoPath = "",
            isDemoMode = true,
            labels = labels,
        )
        assertEquals(0, partyScreenSum.compareTo(partyPdf.grandTotalAmount))
        assertTrue(partyPdf.isDemoWatermark)

        val farmRows = BiltiCalculator.reportByFarm(activeBiltis)
        val farmScreenSum = farmRows.fold(BigDecimal.ZERO) { acc, r -> acc.add(r.totalRakam) }
        val farmPdf = PdfReportBuilders.buildGroupReport(
            title = labels.farmReportTitle,
            fileSlug = "farm",
            rowsInput = farmRows,
            filterSummary = "Sab",
            businessName = "Demo Shop",
            businessLogoPath = "",
            isDemoMode = true,
            labels = labels,
        )
        assertEquals(0, farmScreenSum.compareTo(farmPdf.grandTotalAmount))

        // Maal report: NO separate variety or chhat names!
        val biltisWithVariety = listOf(
            Bilti(
                biltiId = "m1",
                dinak = LocalDate.of(2026, 5, 1),
                party = "P1",
                farm = "F1",
                lines = listOf(
                    BiltiLine("ml1", "m1", 1, "Tamatar", LineType.VARIETY, "Desi Special", BigDecimal("5"), BigDecimal("50"), BigDecimal("20"), RateUnit.KG, BigDecimal("1000")),
                    BiltiLine("ml2", "m1", 2, "Tamatar", LineType.CHHAT, "Pila Chhat", BigDecimal("1"), BigDecimal("10"), BigDecimal("5"), RateUnit.KG, BigDecimal("50")),
                ),
            )
        )
        val maalRows = BiltiCalculator.reportByMaal(biltisWithVariety)
        val maalScreenSum = maalRows.fold(BigDecimal.ZERO) { acc, r -> acc.add(r.totalRakam) }
        val maalPdf = PdfReportBuilders.buildMaalReport(
            maalRows = maalRows,
            filterSummary = "Sab",
            businessName = "Shop",
            businessLogoPath = "",
            isDemoMode = false,
            labels = labels,
        )
        assertEquals(0, maalScreenSum.compareTo(maalPdf.grandTotalAmount))
        val allText = maalPdf.rows.flatMap { it.cells }.joinToString(" ")
        assertFalse("Maal PDF must not include variety name", allText.contains("Desi Special", ignoreCase = true))
        assertFalse("Maal PDF must not include chhat name", allText.contains("Pila Chhat", ignoreCase = true))
        assertFalse("Maal PDF must not include Chhat tag", allText.contains("Chhat", ignoreCase = true))
    }

    @Test
    fun pdfTotals_kharchaAndStock_matchScreenTotals() {
        val labels = FarmerBookPdfGenerator.localizedLabels(context, AppLanguage.ENGLISH)
        val stocks = listOf(
            StockEntry("s1", LocalDate.of(2026, 5, 1), "Purva Farm", "Urea", StockType.AAYA, BigDecimal("10"), StockUnit.KG, BigDecimal("100")),
            StockEntry("s2", LocalDate.of(2026, 5, 2), "Purva Farm", "Urea", StockType.AAYA, BigDecimal("10"), StockUnit.KG, BigDecimal("120")),
            StockEntry("s3", LocalDate.of(2026, 5, 3), "Purva Farm", "Urea", StockType.LAGA, BigDecimal("15"), StockUnit.KG),
        )
        val balances = StockFifoCalculator.calculateBalances(stocks)
        val manualKharcha = listOf(
            KharchaEntry("k1", LocalDate.of(2026, 5, 3), "Purva Farm", KharchaType.KHARCHA, "Mazdoori", "Labour", BigDecimal("500")),
            KharchaEntry("k2", LocalDate.of(2026, 5, 3), "Purva Farm", KharchaType.PARAPTI, "Advance", "Cash", BigDecimal("5000")),
        )
        val kharchaSummary = KharchaCalculator.summarize(manualKharcha, balances, "[stock se]")

        val kharchaPdf = PdfReportBuilders.buildKharchaReport(
            summary = kharchaSummary,
            filterSummary = "May 2026",
            businessName = "Test Mandi",
            businessLogoPath = "",
            isDemoMode = false,
            labels = labels,
        )
        assertEquals(0, kharchaSummary.shesh.compareTo(kharchaPdf.grandTotalAmount))
        assertEquals(0, kharchaSummary.totalParapti.compareTo(kharchaPdf.secondaryTotalAmount))
        assertEquals(0, kharchaSummary.totalKharcha.compareTo(kharchaPdf.tertiaryTotalAmount))

        val stockPdf = PdfReportBuilders.buildStockReport(
            balances = balances,
            filterSummary = "All",
            businessName = "Test Mandi",
            businessLogoPath = "",
            isDemoMode = false,
            labels = labels,
        )
        val screenStockValue = balances.fold(BigDecimal.ZERO) { acc, b -> acc.add(b.bachaValue ?: BigDecimal.ZERO) }
        val screenLagaCost = balances.fold(BigDecimal.ZERO) { acc, b -> acc.add(b.lagaValue ?: BigDecimal.ZERO) }
        assertEquals(0, screenStockValue.compareTo(stockPdf.grandTotalAmount))
        assertEquals(0, screenLagaCost.compareTo(stockPdf.secondaryTotalAmount))
    }

    @Test
    fun pdfGenerator_handles1000PlusRows_overflowParchi_demoFlag_andCleanup() = runTest {
        val labels = FarmerBookPdfGenerator.localizedLabels(context, AppLanguage.HINDI)

        // 1,050 rows multi-page report
        val manyRows = (1..1050).map { i ->
            GroupReportRow(
                key = "p$i",
                label = "पार्टी नाम बहुत लंबा है क्रमांक $i — ₹ जांच",
                biltiCount = 2,
                totalPeti = BigDecimal("10"),
                totalWajan = BigDecimal("100"),
                totalRakam = BigDecimal("1500"),
                totalParapat = BigDecimal("1000"),
                totalBaaki = BigDecimal("500"),
                isAdvance = false,
                pendingAmountLineCount = 0,
            )
        }
        val spec = PdfReportBuilders.buildGroupReport(
            title = labels.partyReportTitle,
            fileSlug = "stress_1050",
            rowsInput = manyRows,
            filterSummary = "सब",
            businessName = "किसान मंडी ₹",
            businessLogoPath = "",
            isDemoMode = true,
            labels = labels,
        )
        val pages = FarmerBookPdfGenerator.planPagesForVerification(spec)
        val totalPlannedRows = pages.sumOf { it.rows.size }
        val sumOfPageSubtotals = pages.fold(BigDecimal.ZERO) { acc, p -> acc.add(p.pageSubtotal) }
        assertTrue("1050 rows should span multiple pages", pages.size >= 10)
        assertEquals("Zero rows may be dropped during pagination", 1050, totalPlannedRows)
        assertEquals(0, spec.grandTotalAmount.compareTo(sumOfPageSubtotals))
        assertTrue("Demo report must carry DEMO watermark flag", spec.isDemoWatermark)

        // Overflow parchi with 60 lines wraps to 2+ pages
        val longBilti = Bilti(
            biltiId = "overflow-1",
            dinak = LocalDate.of(2026, 5, 10),
            party = "लम्बी पर्ची पार्टी",
            farm = "Purva Farm",
            biltiNo = "999",
            lines = (1..60).map { idx ->
                BiltiLine("ol$idx", "overflow-1", idx, "Tamatar", LineType.VARIETY, "Variety $idx", BigDecimal("1"), BigDecimal("10"), BigDecimal("20"), RateUnit.KG, BigDecimal("200"))
            },
        )
        val parchiSpec = PdfReportBuilders.buildBiltiParchi(longBilti, "किसान मंडी", "", false, labels)
        val parchiPages = FarmerBookPdfGenerator.planPagesForVerification(parchiSpec)
        assertTrue("60-line parchi must overflow onto 2+ pages", parchiPages.size >= 2)
        assertEquals(parchiSpec.rows.size, parchiPages.sumOf { it.rows.size })
        assertFalse("Real sheet parchi must not carry DEMO watermark", parchiSpec.isDemoWatermark)

        // Real cache directory cleanup check
        val cacheDir = File(context.cacheDir, FarmerBookPdfGenerator.SHARED_PDF_DIR).apply { mkdirs() }
        val stalePdf = File(cacheDir, "FarmerBook_old_test.pdf").apply { writeText("%PDF-1.4 stale") }
        assertTrue(stalePdf.exists())
        FarmerBookPdfGenerator.cleanupOldPdfs(context, maxAgeMillis = 0L)
        assertFalse("Old PDF should be cleaned up automatically", stalePdf.exists())
        val remaining = cacheDir.listFiles().orEmpty()
        assertTrue("All cached PDFs should be removed on cleanup", remaining.isEmpty())
    }

    @Test
    fun jaanchEngine_detectsAll6IssueTypes_withoutMutatingSourceData() {
        val today = LocalDate.of(2026, 5, 10)
        val biltis = listOf(
            // PAISA_KHAALI + BILTI_NO_DOHRA + KUL_ALAG
            Bilti(
                biltiId = "b1",
                dinak = today,
                party = "Party A",
                farm = "Purva",
                biltiNo = "50",
                lines = listOf(BiltiLine("l1", "b1", 1, "Baigan", LineType.VARIETY, "", BigDecimal("5"), BigDecimal("50"), null, RateUnit.KG, null)),
            ),
            // BILTI_NO_DOHRA + AJEEB_TARIKH (future date)
            Bilti(
                biltiId = "b2",
                dinak = today.plusDays(3),
                party = "Party B",
                farm = "Purva",
                biltiNo = "50",
                lines = listOf(BiltiLine("l2", "b2", 1, "Tamatar", LineType.VARIETY, "", BigDecimal("5"), BigDecimal("50"), BigDecimal("10"), RateUnit.KG, BigDecimal("500"))),
            ),
        )
        // STOCK_MINUS (LAGA > AAYA after historical edit)
        val stocks = listOf(
            StockEntry("st1", today.minusDays(5), "Purva", "Dawa X", StockType.AAYA, BigDecimal("2"), StockUnit.KG, BigDecimal("100")),
            StockEntry("st2", today.minusDays(1), "Purva", "Dawa X", StockType.LAGA, BigDecimal("5"), StockUnit.KG),
        )
        val issues = JaanchEngine.audit(
            biltis = biltis,
            storedTotalsByBiltiId = mapOf("b1" to BigDecimal("999")),
            stockEntries = stocks,
            rawSheetNumberErrors = listOf("b2" to "Bilti Line / Wajan: abc"),
            today = today,
        )

        val types = issues.map { it.type }.toSet()
        assertTrue(types.contains(JaanchIssueType.PAISA_KHAALI))
        assertTrue(types.contains(JaanchIssueType.BILTI_NO_DOHRA))
        assertTrue(types.contains(JaanchIssueType.KUL_ALAG))
        assertTrue(types.contains(JaanchIssueType.AJEEB_TARIKH))
        assertTrue(types.contains(JaanchIssueType.GALAT_ANK))
        assertTrue(types.contains(JaanchIssueType.STOCK_MINUS))

        // Confirm zero mutation of source lists
        assertEquals(2, biltis.size)
        assertEquals(null, biltis[0].lines[0].rakam)
        assertEquals(2, stocks.size)
    }

    @Test
    fun backupCopy_handlesSuccessAndErrors() = runTest {
        var nextResponse: Response<ResponseBody> = Response.success(
            """{"id":"backup-1","name":"Kisan - Backup","webViewLink":"https://drive.google.com/file/d/backup-1/view"}"""
                .toResponseBody("application/json".toMediaType())
        )
        val fakeDrive = object : GoogleDriveRestApi {
            override suspend fun listFiles(authHeader: String, query: String, fields: String, spaces: String, pageSize: Int) =
                Response.success("{}".toResponseBody("application/json".toMediaType()))
            override suspend fun getFile(authHeader: String, fileId: String, fields: String) =
                Response.success("{}".toResponseBody("application/json".toMediaType()))
            override suspend fun createFile(authHeader: String, fields: String, body: RequestBody) =
                Response.success("{}".toResponseBody("application/json".toMediaType()))
            override suspend fun updateFileMetadata(authHeader: String, fileId: String, fields: String, body: RequestBody) =
                Response.success("{}".toResponseBody("application/json".toMediaType()))
            override suspend fun uploadMultipartFile(authHeader: String, uploadType: String, fields: String, body: RequestBody) =
                Response.success("{}".toResponseBody("application/json".toMediaType()))
            override suspend fun copyFile(authHeader: String, fileId: String, fields: String, body: RequestBody) = nextResponse
        }
        val fakeSheets = object : GoogleSheetsRestApi {
            override suspend fun createSpreadsheet(authHeader: String, body: RequestBody) =
                Response.success("{}".toResponseBody("application/json".toMediaType()))
            override suspend fun getSpreadsheetMetadata(authHeader: String, spreadsheetId: String, fields: String) =
                Response.success("{}".toResponseBody("application/json".toMediaType()))
            override suspend fun batchUpdate(authHeader: String, spreadsheetId: String, body: RequestBody) =
                Response.success("{}".toResponseBody("application/json".toMediaType()))
            override suspend fun batchGetValues(authHeader: String, spreadsheetId: String, ranges: List<String>, valueRenderOption: String, dateTimeRenderOption: String) =
                Response.success("{}".toResponseBody("application/json".toMediaType()))
        }
        val svc = GoogleSheetService(fakeDrive, fakeSheets)

        val ok = svc.copySpreadsheetBackup("tok", "sheet-1", "Kisan - Backup")
        assertTrue(ok is SheetBackupResult.Success)
        assertEquals("backup-1", (ok as SheetBackupResult.Success).fileId)

        nextResponse = Response.error(401, "unauth".toResponseBody("application/json".toMediaType()))
        assertEquals(SheetBackupResult.TokenExpired, svc.copySpreadsheetBackup("tok", "sheet-1", "Backup"))

        nextResponse = Response.error(403, "denied".toResponseBody("application/json".toMediaType()))
        assertEquals(SheetBackupResult.PermissionDenied, svc.copySpreadsheetBackup("tok", "sheet-1", "Backup"))

        nextResponse = Response.error(500, "err".toResponseBody("application/json".toMediaType()))
        assertEquals(SheetBackupResult.NetworkError, svc.copySpreadsheetBackup("tok", "sheet-1", "Backup"))
    }

    @Test
    fun localizedPdfLabels_workInAll3Languages() {
        val hinglish = FarmerBookPdfGenerator.localizedLabels(context, AppLanguage.HINGLISH)
        val hindi = FarmerBookPdfGenerator.localizedLabels(context, AppLanguage.HINDI)
        val english = FarmerBookPdfGenerator.localizedLabels(context, AppLanguage.ENGLISH)

        assertEquals("Bilti Parchi", hinglish.parchiTitle)
        assertEquals("बिल्टी पर्ची", hindi.parchiTitle)
        assertEquals("Bill Receipt", english.parchiTitle)

        assertEquals("DEMO", hinglish.demoWatermark)
        assertEquals("DEMO", hindi.demoWatermark)
        assertEquals("DEMO", english.demoWatermark)
    }
}
