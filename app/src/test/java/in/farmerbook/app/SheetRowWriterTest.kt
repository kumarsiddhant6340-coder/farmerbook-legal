package `in`.farmerbook.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SheetRowWriterTest {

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
    private val suchiHeaders = listOf("Tarah", "Naam", "Kis Maal Ki", "Mobile", "Chalu", "Kram")

    private fun emptyTabs() = Triple(
        SheetTabState(10, biltiHeaders, emptyMap()),
        SheetTabState(20, lineHeaders, emptyMap()),
        SheetTabState(30, badlavHeaders, emptyMap()),
    )

    private fun sampleBilti(
        biltiId: String = "b-1",
        rate: BigDecimal? = BigDecimal("40"),
        rakam: BigDecimal? = BigDecimal("2000"),
        parapat: BigDecimal? = BigDecimal("500"),
        note: String = "seedha",
        haalat: RecordStatus = RecordStatus.CHALU,
        rev: Int = 1,
    ) = Bilti(
        biltiId = biltiId,
        dinak = LocalDate.of(2026, 3, 15),
        party = "Ramesh Traders",
        farm = "Kisan Bag",
        grahak = "Mohan",
        biltiNo = "101",
        photoLink = "",
        parapat = parapat,
        note = note,
        haalat = haalat,
        rev = rev,
        lines = listOf(
            BiltiLine(
                lineId = "l-1",
                biltiId = biltiId,
                order = 1,
                maal = "Tamatar",
                prakar = LineType.VARIETY,
                variety = "Hybrid",
                peti = BigDecimal("10"),
                wajan = BigDecimal("50"),
                rate = rate,
                rateUnit = RateUnit.KG,
                rakam = rakam,
                haalat = haalat,
                rev = rev,
            ),
            BiltiLine(
                lineId = "l-2",
                biltiId = biltiId,
                order = 2,
                maal = "Tamatar",
                prakar = LineType.CHHAT,
                variety = "",
                peti = BigDecimal("2"),
                wajan = BigDecimal("10"),
                rate = rate,
                rateUnit = RateUnit.PETI,
                rakam = if (rate != null) BigDecimal("80") else null,
                haalat = haalat,
                rev = rev,
            ),
        ),
    )

    @Test
    fun atomicCreate_putsBiltiAllLinesAndNewSuchiInOneBatchUpdate() {
        val (bt, lt, logt) = emptyTabs()
        val suchiTab = SheetTabState(40, suchiHeaders, emptyMap())
        val json = SheetRowWriter.buildAtomicBiltiBatchUpdateJson(
            bilti = sampleBilti(),
            targetRev = 1,
            isCreate = true,
            operationLabel = "CREATE",
            oldSummaryText = "",
            newSummaryText = "",
            newSuchiItems = listOf(Triple("PARTY", "Ramesh Traders", ""), Triple("MAAL", "Tamatar", "")),
            biltiTab = bt,
            lineTab = lt,
            badlavTab = logt,
            suchiTab = suchiTab,
            existingSuchiKeys = emptySet(),
            nowIso = "2026-03-15T10:00:00Z",
        )
        assertNotNull(json)
        val s = json!!
        assertTrue(s.contains("\"sheetId\":10")) // Bilti
        assertTrue(s.contains("\"sheetId\":20")) // Bilti Line
        assertTrue(s.contains("\"sheetId\":40")) // Suchi
        assertTrue(s.contains("\"l-1\"") && s.contains("\"l-2\""))
        assertFalse(s.contains("deleteDimension"))
        // Create does not append Badlav Log
        assertFalse(s.contains("\"sheetId\":30"))
    }

    @Test
    fun blankRateRakamParapat_emitEmptyCellsNotZero() {
        val (bt, lt, _) = emptyTabs()
        val bilti = sampleBilti(rate = null, rakam = null, parapat = null)
        val biltiCells = SheetRowWriter.biltiCellMap(bilti, 1, "2026-03-15T10:00:00Z")
        val lineCells = SheetRowWriter.lineCellMap(bilti.lines.first(), bilti.biltiId, 1)

        assertEquals(SheetCellValue.Empty, biltiCells["Kul Rakam"])
        assertEquals(SheetCellValue.Empty, biltiCells["Parapat"])
        assertEquals(SheetCellValue.Empty, lineCells["Rate"])
        assertEquals(SheetCellValue.Empty, lineCells["Rakam"])

        val json = SheetRowWriter.buildAtomicBiltiBatchUpdateJson(
            bilti = bilti,
            targetRev = 1,
            isCreate = true,
            operationLabel = "CREATE",
            oldSummaryText = "",
            newSummaryText = "",
            newSuchiItems = emptyList(),
            biltiTab = bt,
            lineTab = lt,
            badlavTab = null,
            suchiTab = null,
            existingSuchiKeys = emptySet(),
        )!!
        assertTrue(json.contains("\"userEnteredValue\":{}"))
    }

    @Test
    fun dateFormattedStrictlyWithoutTime_andFormulaTextStoredAsLiteralStringValue() {
        val (bt, lt, _) = emptyTabs()
        val bilti = sampleBilti(note = "=1+1")
        val json = SheetRowWriter.buildAtomicBiltiBatchUpdateJson(
            bilti = bilti,
            targetRev = 1,
            isCreate = true,
            operationLabel = "CREATE",
            oldSummaryText = "",
            newSummaryText = "",
            newSuchiItems = emptyList(),
            biltiTab = bt,
            lineTab = lt,
            badlavTab = null,
            suchiTab = null,
            existingSuchiKeys = emptySet(),
            nowIso = "2026-03-15T14:22:33Z",
        )!!
        assertTrue(json.contains("\"stringValue\":\"15/03/2026\""))
        assertTrue(json.contains("\"stringValue\":\"=1+1\""))
        assertFalse(json.contains("formulaValue"))
    }

    @Test
    fun idempotentRetryOnCreate_skipsDuplicateWhenBiltiAndAllLinesExist() {
        val bRows = listOf(biltiHeaders, listOf("b-1", "15/03/2026", "Ramesh", "Bag", "", "", "", "12", "60", "2080", "500", "", "CHALU", "1", ""))
        val lRows = listOf(
            lineHeaders,
            listOf("l-1", "b-1", "1", "Tamatar", "VARIETY", "Hybrid", "10", "50", "40", "KG", "2000", "CHALU", "1"),
            listOf("l-2", "b-1", "2", "Tamatar", "CHHAT", "", "2", "10", "40", "PETI", "80", "CHALU", "1"),
        )
        val bt = SheetRowWriter.parseTabState(10, bRows, "BiltiID")
        val lt = SheetRowWriter.parseTabState(20, lRows, "LineID")

        val json = SheetRowWriter.buildAtomicBiltiBatchUpdateJson(
            bilti = sampleBilti(),
            targetRev = 1,
            isCreate = true,
            operationLabel = "CREATE",
            oldSummaryText = "",
            newSummaryText = "",
            newSuchiItems = emptyList(),
            biltiTab = bt,
            lineTab = lt,
            badlavTab = null,
            suchiTab = null,
            existingSuchiKeys = emptySet(),
        )
        assertNull(json)
    }

    @Test
    fun trashUpdate_locatesRowByIdAfterReordering_appendsBadlavLog_neverDeletes() {
        // Put target bilti at row index 2 (after another row was inserted at index 1)
        val bRows = listOf(
            biltiHeaders,
            listOf("other-id", "14/03/2026", "Other", "OtherBag", "", "", "", "5", "25", "500", "", "", "CHALU", "1", ""),
            listOf("b-1", "15/03/2026", "Ramesh", "Bag", "", "", "", "12", "60", "2080", "500", "", "CHALU", "1", ""),
        )
        val lRows = listOf(
            lineHeaders,
            listOf("other-line", "other-id", "1", "Aloo", "VARIETY", "", "5", "25", "20", "KG", "500", "CHALU", "1"),
            listOf("l-2", "b-1", "2", "Tamatar", "CHHAT", "", "2", "10", "40", "PETI", "80", "CHALU", "1"),
            listOf("l-1", "b-1", "1", "Tamatar", "VARIETY", "Hybrid", "10", "50", "40", "KG", "2000", "CHALU", "1"),
        )
        val bt = SheetRowWriter.parseTabState(10, bRows, "BiltiID")
        val lt = SheetRowWriter.parseTabState(20, lRows, "LineID")
        val logt = SheetTabState(30, badlavHeaders, emptyMap())

        val json = SheetRowWriter.buildAtomicBiltiBatchUpdateJson(
            bilti = sampleBilti(haalat = RecordStatus.KACHRA, rev = 2),
            targetRev = 2,
            isCreate = false,
            operationLabel = "TRASH",
            oldSummaryText = "old",
            newSummaryText = "new",
            newSuchiItems = emptyList(),
            biltiTab = bt,
            lineTab = lt,
            badlavTab = logt,
            suchiTab = null,
            existingSuchiKeys = emptySet(),
            nowIso = "2026-03-16T09:00:00Z",
        )!!
        assertTrue(json.contains("\"rowIndex\":2")) // Located by ID, NOT hardcoded row 1
        assertTrue(json.contains("\"stringValue\":\"KACHRA\""))
        assertTrue(json.contains("\"sheetId\":30")) // Badlav Log appended
        assertFalse(json.contains("deleteDimension")) // Row NEVER deleted from Sheet
    }

    @Test
    fun detectConflict_flagsMismatchBetweenRemoteAndBaseRev() {
        assertFalse(SheetRowWriter.detectConflict(remoteRev = 2, baseRev = 2))
        assertTrue(SheetRowWriter.detectConflict(remoteRev = 3, baseRev = 2))
    }

    @Test
    fun buildPhotoLinkUpdateJson_updatesOnlyPhotoLinkCellByIdAsStringValue() {
        val bRows = listOf(
            biltiHeaders,
            listOf("other", "14/03/2026", "X", "Y", "", "", "", "1", "1", "1", "", "", "CHALU", "1", ""),
            listOf("b-1", "15/03/2026", "Ramesh", "Bag", "", "", "", "12", "60", "2080", "500", "", "CHALU", "1", ""),
        )
        val bt = SheetRowWriter.parseTabState(10, bRows, "BiltiID")
        val url = "https://drive.google.com/file/d/abc123/view"
        val json = SheetRowWriter.buildPhotoLinkUpdateJson(bt, "b-1", url)!!
        assertTrue(json.contains("\"rowIndex\":2"))
        assertTrue(json.contains("\"columnIndex\":6"))
        assertTrue(json.contains("\"stringValue\":\"$url\""))
        assertFalse(json.contains("formulaValue"))
    }
}
