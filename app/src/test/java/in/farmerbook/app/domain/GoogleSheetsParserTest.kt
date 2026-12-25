package `in`.farmerbook.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class GoogleSheetsParserTest {

    @Test
    fun schema_containsAllSevenTabsWithIndianLocaleAndKolkataTimezone() {
        assertEquals("en_IN", SheetSchema.LOCALE)
        assertEquals("Asia/Kolkata", SheetSchema.TIME_ZONE)
        assertEquals("1", SheetSchema.SCHEMA_VERSION)
        val tabNames = SheetSchema.ALL_TABS.map { it.first }
        assertEquals(
            listOf("Bilti", "Bilti Line", "Kharcha", "Stock", "Suchi", "Settings", "Badlav Log"),
            tabNames,
        )
        assertTrue(SheetSchema.BILTI_HEADERS.contains("BiltiID"))
        assertTrue(SheetSchema.BILTI_HEADERS.contains("Kul Rakam"))
        assertTrue(SheetSchema.BILTI_LINE_HEADERS.contains("Rate Unit"))
        assertTrue(SheetSchema.BADLAV_LOG_HEADERS.contains("Purana"))
    }

    @Test
    fun parseAll_resolvesReorderedColumnsByHeaderName() {
        val biltiRows = listOf(
            listOf<Any?>("Party", "BiltiID", "Farm", "Dinak", "Parapat", "Haalat"),
            listOf<Any?>("Suresh Traders", "B1", "Ramnagar", "15/03/2025", "5000", "CHALU"),
        )
        val lineRows = listOf(
            listOf<Any?>("Rakam", "Maal", "LineID", "BiltiID", "Rate Unit", "Rate", "Wajan", "Peti", "Prakar"),
            listOf<Any?>("12000", "Tamatar", "L1", "B1", "KG", "20", "600", "30", "VARIETY"),
        )

        val parsed = GoogleSheetsParser.parseAll(biltiRows = biltiRows, lineRows = lineRows)

        assertEquals(1, parsed.biltis.size)
        val b = parsed.biltis.first()
        assertEquals("B1", b.biltiId)
        assertEquals("Suresh Traders", b.party)
        assertEquals("Ramnagar", b.farm)
        assertEquals(LocalDate.of(2025, 3, 15), b.dinak)
        assertEquals(BigDecimal("5000"), b.parapat)
        assertEquals(1, b.lines.size)
        assertEquals("Tamatar", b.lines.first().maal)
        assertEquals(BigDecimal("12000"), b.lines.first().rakam)
        assertTrue(parsed.rawNumberErrors.isEmpty())
    }

    @Test
    fun parseDate_supportsExcelSerialNumberAndIndianFormat() {
        assertEquals(LocalDate.of(2025, 1, 1), GoogleSheetsParser.parseDate(45658))
        assertEquals(LocalDate.of(2025, 1, 1), GoogleSheetsParser.parseDate("45658"))
        assertEquals(LocalDate.of(2025, 4, 29), GoogleSheetsParser.parseDate("29/04/2025"))
        assertNull(GoogleSheetsParser.parseDate(""))
    }

    @Test
    fun parseAll_recordsCorruptNumericCellWithoutCrashing() {
        val biltiRows = listOf(
            listOf<Any?>("BiltiID", "Dinak", "Party", "Farm"),
            listOf<Any?>("B2", "10/02/2025", "Kisan Mandi", "Purba"),
        )
        val lineRows = listOf(
            listOf<Any?>("LineID", "BiltiID", "Maal", "Wajan", "Rate", "Rakam"),
            listOf<Any?>("L2", "B2", "Baigan", "abc", "30", "900"),
        )

        val parsed = GoogleSheetsParser.parseAll(biltiRows = biltiRows, lineRows = lineRows)

        assertEquals(1, parsed.biltis.size)
        assertNull(parsed.biltis.first().lines.first().wajan)
        assertEquals(1, parsed.rawNumberErrors.size)
        val err = parsed.rawNumberErrors.first()
        assertEquals("Bilti Line", err.tab)
        assertEquals("L2", err.recordId)
        assertEquals("Wajan", err.column)
        assertEquals("abc", err.rawValue)
    }

    @Test
    fun parseAll_keepsBlankRateRakamParapatAsNullNotZero() {
        val biltiRows = listOf(
            listOf<Any?>("BiltiID", "Dinak", "Party", "Farm", "Parapat"),
            listOf<Any?>("B3", "11/02/2025", "Raju", "West", ""),
        )
        val lineRows = listOf(
            listOf<Any?>("LineID", "BiltiID", "Maal", "Peti", "Wajan", "Rate", "Rakam"),
            listOf<Any?>("L3", "B3", "Amrud", "10", "150", "", ""),
        )

        val parsed = GoogleSheetsParser.parseAll(biltiRows = biltiRows, lineRows = lineRows)

        val b = parsed.biltis.first()
        assertNull(b.parapat)
        assertNull(b.lines.first().rate)
        assertNull(b.lines.first().rakam)
    }

    @Test
    fun parseAll_preservesKachraStatusAndStoredRakamAsTruth() {
        val biltiRows = listOf(
            listOf<Any?>("BiltiID", "Dinak", "Party", "Farm", "Haalat"),
            listOf<Any?>("B4", "12/02/2025", "Mohan", "East", "KACHRA"),
        )
        val lineRows = listOf(
            listOf<Any?>("LineID", "BiltiID", "Maal", "Wajan", "Rate", "Rakam", "Haalat"),
            // Wajan * Rate = 1000, but stored Rakam = 950 -> Rakam hi sach hai
            listOf<Any?>("L4", "B4", "Aloo", "100", "10", "950", "KACHRA"),
        )

        val parsed = GoogleSheetsParser.parseAll(biltiRows = biltiRows, lineRows = lineRows)

        val b = parsed.biltis.first()
        assertEquals(RecordStatus.KACHRA, b.haalat)
        val line = b.lines.first()
        assertEquals(RecordStatus.KACHRA, line.haalat)
        assertEquals(BigDecimal("950"), line.rakam)
        assertTrue(line.rakamManuallyEdited)
    }

    @Test
    fun parseAll_parsesSuchiActiveInactiveAndSettings() {
        val suchiRows = listOf(
            listOf<Any?>("Tarah", "Naam", "Kis Maal Ki", "Chalu"),
            listOf<Any?>("PARTY", "Patel Agency", "", "HAAN"),
            listOf<Any?>("PARTY", "Old Party", "", "NAHI"),
            listOf<Any?>("FARM", "Naya Khet", "", "HAAN"),
            listOf<Any?>("MAAL", "Baigan", "", "HAAN"),
            listOf<Any?>("VARIETY", "Bharta", "Baigan", "HAAN"),
        )
        val settingsRows = listOf(
            listOf<Any?>("Naam", "Value"),
            listOf<Any?>("vyaparNaam", "Kisan Fresh"),
            listOf<Any?>("schemaVersion", "1"),
        )

        val parsed = GoogleSheetsParser.parseAll(
            biltiRows = emptyList(),
            lineRows = emptyList(),
            suchiRows = suchiRows,
            settingsRows = settingsRows,
        )

        assertEquals(listOf("Patel Agency"), parsed.parties)
        assertEquals(listOf("Naya Khet"), parsed.farms)
        assertEquals(listOf("Baigan"), parsed.maals)
        assertEquals(listOf("Bharta"), parsed.varietiesByMaal["baigan"])
        assertEquals("Kisan Fresh", parsed.settings["vyaparNaam"])
        assertEquals("1", parsed.settings["schemaVersion"])
    }
}
