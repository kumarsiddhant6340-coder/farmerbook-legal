package `in`.farmerbook.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/**
 * One-test-per-rule verification for Section 15.1 (a–h) and all FarmerBook domain rules.
 * Total: 25 distinct @Test functions.
 */
class DomainCalculationTest {

    private fun bd(s: String) = BigDecimal(s)

    private fun sampleBilti15a(
        biltiId: String = "b-15a",
        chhatRate: String = "50",
        chhatRakam: String = "500",
        gulabiRakam: BigDecimal? = bd("17595"),
        parapat: BigDecimal? = bd("50000"),
        dinak: LocalDate = LocalDate.of(2026, 12, 24),
        biltiNo: String = "101",
    ) = Bilti(
        biltiId = biltiId,
        dinak = dinak,
        party = "Kisan Traders",
        farm = "Purva Farm",
        biltiNo = biltiNo,
        parapat = parapat,
        lines = listOf(
            BiltiLine("$biltiId-l1", biltiId, 1, "BAIGAN", LineType.VARIETY, "Hara", bd("90"), bd("1350"), bd("24"), RateUnit.KG, bd("32400")),
            BiltiLine("$biltiId-l2", biltiId, 2, "BAIGAN", LineType.VARIETY, "Gulabi", bd("51"), bd("765"), bd("23"), RateUnit.KG, gulabiRakam),
            BiltiLine("$biltiId-l3", biltiId, 3, "BAIGAN", LineType.VARIETY, "Kala", bd("20"), bd("300"), bd("24"), RateUnit.KG, bd("7200")),
            BiltiLine("$biltiId-l4", biltiId, 4, "BAIGAN", LineType.CHHAT, "", bd("10"), bd("150"), bd(chhatRate), RateUnit.PETI, bd(chhatRakam)),
            BiltiLine("$biltiId-l5", biltiId, 5, "AMRUD", LineType.VARIETY, "", bd("40"), bd("800"), bd("30"), RateUnit.KG, bd("24000")),
        ),
    )

    @Test
    fun s15_1a_multiMaalVarietyChhatAndTotals() {
        val summary = BiltiCalculator.summarizeBilti(sampleBilti15a())

        val baigan = summary.maalSummaries.first { it.maalKey == "baigan" }
        assertEquals(0, baigan.totalPeti.compareTo(bd("171")))
        assertEquals(0, baigan.totalWajan.compareTo(bd("2565")))
        assertEquals(0, baigan.totalRakam.compareTo(bd("57695.00")))
        assertEquals(0, baigan.rateExcludingChhat!!.compareTo(bd("23.68")))

        val amrud = summary.maalSummaries.first { it.maalKey == "amrud" }
        assertEquals(0, amrud.totalPeti.compareTo(bd("40")))
        assertEquals(0, amrud.totalWajan.compareTo(bd("800")))
        assertEquals(0, amrud.totalRakam.compareTo(bd("24000.00")))
        assertEquals(0, amrud.rateExcludingChhat!!.compareTo(bd("30.00")))

        assertEquals(0, summary.totalPeti.compareTo(bd("211")))
        assertEquals(0, summary.totalWajan.compareTo(bd("3365")))
        assertEquals(0, summary.totalRakam.compareTo(bd("81695.00")))
        assertEquals(0, summary.parapat.compareTo(bd("50000.00")))
        assertEquals(0, summary.baaki.compareTo(bd("31695.00")))
        assertFalse(summary.isAdvance)
    }

    @Test
    fun s15_1b_chhatRateChangeDoesNotChangeBaiganRate() {
        val summary = BiltiCalculator.summarizeBilti(sampleBilti15a(chhatRate = "60", chhatRakam = "600"))
        val baigan = summary.maalSummaries.first { it.maalKey == "baigan" }
        assertEquals(0, baigan.totalRakam.compareTo(bd("57795.00")))
        assertEquals(0, baigan.rateExcludingChhat!!.compareTo(bd("23.68")))
        assertEquals(0, summary.totalRakam.compareTo(bd("81795.00")))
    }

    @Test
    fun s15_1c_reportNeverListsVarietyOrChhatAsMaal() {
        val keys = BiltiCalculator.reportByMaal(listOf(sampleBilti15a())).map { it.maalKey }.toSet()
        assertEquals(setOf("baigan", "amrud"), keys)
    }

    @Test
    fun s15_1d_rateDerivedFromRakamAndZeroWeightSafe() {
        val rate = BiltiCalculator.calculateRateFromRakam(bd("20"), bd("400"), bd("10000"), RateUnit.KG)
        assertEquals(0, rate!!.compareTo(bd("25.00")))
        assertNull(BiltiCalculator.calculateRateFromRakam(bd("20"), BigDecimal.ZERO, bd("10000"), RateUnit.KG))
        assertNull(BiltiCalculator.calculateRateFromRakam(bd("20"), null, bd("10000"), RateUnit.KG))
        assertEquals("-", MathAndFormat.formatRateOrDash(null))
    }

    @Test
    fun s15_1e_blankGulabiRakamRateIs24AndMarksPending() {
        val summary = BiltiCalculator.summarizeBilti(sampleBilti15a(gulabiRakam = null))
        val baigan = summary.maalSummaries.first { it.maalKey == "baigan" }
        assertEquals(0, baigan.rateExcludingChhat!!.compareTo(bd("24.00")))
        assertEquals(1, baigan.pendingAmountLineCount)
        assertEquals(1, summary.pendingAmountLineCount)
        assertEquals(0, baigan.totalRakam.compareTo(bd("40100.00")))
    }

    @Test
    fun s15_1f_stockFifoCalculation() {
        val entries = listOf(
            StockEntry("s1", LocalDate.of(2026, 12, 1), "Farm A", "Urea", StockType.AAYA, bd("10"), StockUnit.BORI, bd("100")),
            StockEntry("s2", LocalDate.of(2026, 12, 2), "Farm A", "Urea", StockType.AAYA, bd("10"), StockUnit.BORI, bd("120")),
            StockEntry("s3", LocalDate.of(2026, 12, 3), "Farm A", "Urea", StockType.LAGA, bd("15"), StockUnit.BORI),
        )
        val urea = StockFifoCalculator.calculateBalances(entries).first()
        assertEquals(0, urea.lagaValue!!.compareTo(bd("1600.00")))
        assertEquals(0, urea.bachaQty.compareTo(bd("5")))
        assertEquals(0, urea.bachaValue!!.compareTo(bd("600.00")))
    }

    @Test
    fun s15_1g_unitConversionCompatibleAndIncompatible() {
        val vol = StockFifoCalculator.addCompatible(bd("1"), StockUnit.LTR, bd("500"), StockUnit.ML)
        assertNotNull(vol)
        assertEquals(0, vol!!.amount.compareTo(bd("1.5")))
        assertEquals(StockUnit.LTR, vol.displayUnit)

        val mass = StockFifoCalculator.addCompatible(bd("2"), StockUnit.KG, bd("250"), StockUnit.GRAM)
        assertNotNull(mass)
        assertEquals(0, mass!!.amount.compareTo(bd("2.25")))
        assertEquals(StockUnit.KG, mass.displayUnit)

        assertNull(StockFifoCalculator.addCompatible(bd("1"), StockUnit.PACKET, bd("1"), StockUnit.KG))
        assertNull(StockFifoCalculator.addCompatible(bd("1"), StockUnit.KG, bd("1"), StockUnit.LTR))
    }

    @Test
    fun s15_1h_additionExpressionParsing() {
        assertEquals(0, MathAndFormat.parseExpression("50+90")!!.compareTo(bd("140")))
        assertEquals(0, MathAndFormat.parseExpression("1,200 + 300.5")!!.compareTo(bd("1500.5")))
        assertNull(MathAndFormat.parseExpression("abc"))
        assertNull(MathAndFormat.parseExpression("50+"))
        assertNull(MathAndFormat.parseExpression("  "))
    }

    @Test
    fun rounding_halfUpTwoDecimals() {
        assertEquals(bd("10.01"), MathAndFormat.roundMoney(bd("10.005")))
        assertEquals(bd("10.02"), MathAndFormat.roundMoney(bd("10.015")))
    }

    @Test
    fun format_indianRupeesAndNegative() {
        assertEquals("Rs 12,34,567", MathAndFormat.formatIndianRupees(bd("1234567")))
        assertEquals("Rs 81,695", MathAndFormat.formatIndianRupees(bd("81695.00")))
        assertEquals("-Rs 500", MathAndFormat.formatIndianRupees(bd("-500")))
    }

    @Test
    fun kachra_excludedAndRestorable() {
        val trashed = sampleBilti15a().copy(haalat = RecordStatus.KACHRA)
        assertTrue(BiltiCalculator.reportByMaal(listOf(trashed)).isEmpty())
        assertTrue(BiltiCalculator.reportByParty(listOf(trashed)).isEmpty())

        val restored = trashed.copy(haalat = RecordStatus.CHALU)
        assertEquals(2, BiltiCalculator.reportByMaal(listOf(restored)).size)
        assertEquals(0, BiltiCalculator.reportByParty(listOf(restored)).first().totalRakam.compareTo(bd("81695.00")))
    }

    @Test
    fun manualRakam_promptsInsteadOfAutoOverwrite() {
        val res = BiltiCalculator.calculateLineFromRate(
            peti = bd("10"),
            wajan = bd("100"),
            rate = bd("25"),
            rateUnit = RateUnit.KG,
            existingRakam = bd("2400"),
            rakamManuallyEdited = true,
        )
        assertEquals(0, res.rakam!!.compareTo(bd("2400")))
        assertEquals(0, res.askUpdateRakamTo!!.compareTo(bd("2500.00")))
    }

    @Test
    fun reports_partyFarmDayMonthNoDoubleCounting() {
        val list = listOf(sampleBilti15a())
        assertEquals(0, BiltiCalculator.reportByParty(list).first().totalRakam.compareTo(bd("81695.00")))
        assertEquals(0, BiltiCalculator.reportByFarm(list).first().totalRakam.compareTo(bd("81695.00")))
        assertEquals(0, BiltiCalculator.reportByDay(list).first().totalRakam.compareTo(bd("81695.00")))
        assertEquals(0, BiltiCalculator.reportByMonth(list).first().totalRakam.compareTo(bd("81695.00")))
    }

    @Test
    fun balance_advanceWhenParapatExceedsTotal() {
        val summary = BiltiCalculator.summarizeBilti(sampleBilti15a(parapat = bd("90000")))
        assertTrue(summary.isAdvance)
        assertEquals(0, summary.baaki.compareTo(bd("-8305.00")))
    }

    @Test
    fun stock_sameDayAayaBeforeLaga() {
        val entries = listOf(
            StockEntry("z-laga", LocalDate.of(2026, 12, 10), "Farm 1", "Neem Oil", StockType.LAGA, bd("500"), StockUnit.ML),
            StockEntry("a-aaya", LocalDate.of(2026, 12, 10), "Farm 1", "Neem Oil", StockType.AAYA, bd("1"), StockUnit.LTR, bd("400")),
        )
        val bal = StockFifoCalculator.calculateBalances(entries).first()
        assertEquals(0, bal.bachaQty.compareTo(bd("0.5")))
        assertEquals(0, bal.lagaValue!!.compareTo(bd("200.00")))
        assertFalse(bal.isNegative)
    }

    @Test
    fun stock_unknownRateStaysNullNotZero() {
        val entries = listOf(
            StockEntry("u1", LocalDate.of(2026, 12, 1), "Farm 1", "Khad", StockType.AAYA, bd("5"), StockUnit.BORI, rate = null),
            StockEntry("u2", LocalDate.of(2026, 12, 2), "Farm 1", "Khad", StockType.LAGA, bd("2"), StockUnit.BORI),
        )
        val bal = StockFifoCalculator.calculateBalances(entries).first()
        assertNull(bal.lagaValue)
        assertNull(bal.bachaValue)
        assertTrue(bal.hasUnknownCost)
    }

    @Test
    fun stock_validateNewLagaBlocksOverConsumption() {
        val existing = listOf(
            StockEntry("a1", LocalDate.of(2026, 12, 1), "Farm 1", "Spray", StockType.AAYA, bd("1"), StockUnit.LTR, bd("500")),
        )
        val tooMuch = StockEntry("l1", LocalDate.of(2026, 12, 2), "Farm 1", "Spray", StockType.LAGA, bd("1500"), StockUnit.ML)
        val check = StockFifoCalculator.validateNewLaga(existing, tooMuch)
        assertFalse(check.isAllowed)
        assertEquals(0, check.availableDisplayQty.compareTo(bd("1")))
        assertEquals(StockUnit.LTR, check.displayUnit)
    }

    @Test
    fun stock_negativeBalanceShownAfterHistoricalEdit() {
        val entries = listOf(
            StockEntry("a1", LocalDate.of(2026, 12, 1), "Farm 1", "Seed", StockType.AAYA, bd("2"), StockUnit.PACKET, bd("200")),
            StockEntry("l1", LocalDate.of(2026, 12, 2), "Farm 1", "Seed", StockType.LAGA, bd("5"), StockUnit.PACKET),
        )
        val bal = StockFifoCalculator.calculateBalances(entries).first()
        assertTrue(bal.isNegative)
        assertEquals(0, bal.bachaQty.compareTo(bd("-3")))
    }

    @Test
    fun stock_healthKhatamKamThreshold20PctTheek() {
        val empty = StockFifoCalculator.calculateBalances(
            listOf(
                StockEntry("a1", LocalDate.of(2026, 12, 1), "F", "X", StockType.AAYA, bd("10"), StockUnit.KG, bd("50")),
                StockEntry("l1", LocalDate.of(2026, 12, 2), "F", "X", StockType.LAGA, bd("10"), StockUnit.KG),
            )
        ).first()
        assertEquals(StockHealth.KHATAM, empty.health)

        val defaultLow = StockFifoCalculator.calculateBalances(
            listOf(
                StockEntry("a1", LocalDate.of(2026, 12, 1), "F", "X", StockType.AAYA, bd("10"), StockUnit.KG, bd("50")),
                StockEntry("l1", LocalDate.of(2026, 12, 2), "F", "X", StockType.LAGA, bd("8"), StockUnit.KG), // 2 left = 20%
            )
        ).first()
        assertEquals(StockHealth.KAM, defaultLow.health)

        val userLow = StockFifoCalculator.calculateBalances(
            listOf(
                StockEntry("a1", LocalDate.of(2026, 12, 1), "F", "X", StockType.AAYA, bd("10"), StockUnit.KG, bd("50"), lowStockThreshold = bd("4")),
                StockEntry("l1", LocalDate.of(2026, 12, 2), "F", "X", StockType.LAGA, bd("6"), StockUnit.KG), // 4 left <= 4
            )
        ).first()
        assertEquals(StockHealth.KAM, userLow.health)

        val ok = StockFifoCalculator.calculateBalances(
            listOf(
                StockEntry("a1", LocalDate.of(2026, 12, 1), "F", "X", StockType.AAYA, bd("10"), StockUnit.KG, bd("50")),
                StockEntry("l1", LocalDate.of(2026, 12, 2), "F", "X", StockType.LAGA, bd("5"), StockUnit.KG), // 5 left > 20%
            )
        ).first()
        assertEquals(StockHealth.THEEK, ok.health)
    }

    @Test
    fun kharcha_autoStockRowAndDawaKhadWarning() {
        val stockBal = StockFifoCalculator.calculateBalances(
            listOf(
                StockEntry("a1", LocalDate.of(2026, 12, 10), "Farm 1", "Neem Oil", StockType.AAYA, bd("1"), StockUnit.LTR, bd("400")),
                StockEntry("l1", LocalDate.of(2026, 12, 10), "Farm 1", "Neem Oil", StockType.LAGA, bd("500"), StockUnit.ML),
            )
        )
        val summary = KharchaCalculator.summarize(
            manualEntries = listOf(
                KharchaEntry("k1", LocalDate.of(2026, 12, 10), "Farm 1", KharchaType.PARAPTI, "Anya", "Advance", bd("1000")),
                KharchaEntry("k2", LocalDate.of(2026, 12, 10), "Farm 1", KharchaType.KHARCHA, "Mazdoori", "Katai", bd("300")),
            ),
            stockBalances = stockBal,
        )
        assertEquals(1, summary.autoStockRows.size)
        assertTrue(summary.autoStockRows.first().isFromStock)
        assertEquals(0, summary.totalKharcha.compareTo(bd("500.00")))
        assertEquals(0, summary.shesh.compareTo(bd("500.00")))
        assertTrue(KharchaCalculator.isDawaKhadBhag("Dawa aur Khad"))
    }

    @Test
    fun fuzzyName_suggestsSimilarWithoutAutoMerge() {
        val existing = listOf("Tamatar", "Baigan", "Amrud")
        assertEquals(listOf("Tamatar"), NameNormalizer.findSimilarNames("Tamater", existing))
        assertFalse(NameNormalizer.isSameName("Tamater", "Tamatar"))
        assertTrue(NameNormalizer.isSameName("  baigan  ", "BAIGAN"))
    }

    @Test
    fun formulaSafety_preservesLiteralPrefixText() {
        assertTrue(NameNormalizer.startsWithFormulaChar("=1+1"))
        assertTrue(NameNormalizer.startsWithFormulaChar("+SUM(A1)"))
        assertEquals("=1+1", NameNormalizer.asLiteralSheetText("=1+1"))
    }

    @Test
    fun financialYear_april1ToMarch31() {
        val (s1, e1) = BiltiCalculator.financialYearBounds(LocalDate.of(2026, 2, 15))
        assertEquals(LocalDate.of(2025, 4, 1), s1)
        assertEquals(LocalDate.of(2026, 3, 31), e1)

        val (s2, e2) = BiltiCalculator.financialYearBounds(LocalDate.of(2026, 4, 1))
        assertEquals(LocalDate.of(2026, 4, 1), s2)
        assertEquals(LocalDate.of(2027, 3, 31), e2)
    }

    @Test
    fun preSaveWarnings_duplicateRakamEqWajanParapatDates3xWeight() {
        val today = LocalDate.of(2026, 12, 24)
        val existing = sampleBilti15a(biltiId = "old", biltiNo = "500")
        val weird = Bilti(
            biltiId = "new",
            dinak = today.plusDays(2), // future date
            party = "Kisan Traders",
            farm = "Purva Farm",
            biltiNo = "500", // duplicate in same farm
            parapat = bd("999"), // > kul rakam
            lines = listOf(
                BiltiLine("wl1", "new", 1, "BAIGAN", LineType.VARIETY, "", bd("5"), bd("500"), bd("1"), RateUnit.KG, bd("500")) // rakam == wajan > 100 & < 1/3 avg 2565
            ),
        )
        val types = BiltiCalculator.checkPreSaveWarnings(weird, listOf(existing), today).map { it.type }.toSet()
        assertTrue(types.contains(BiltiWarningType.DUPLICATE_BILTI_NO_IN_FARM))
        assertTrue(types.contains(BiltiWarningType.RAKAM_EQUALS_WAJAN_OVER_100))
        assertTrue(types.contains(BiltiWarningType.PARAPAT_GREATER_THAN_TOTAL))
        assertTrue(types.contains(BiltiWarningType.FUTURE_DATE))
        assertTrue(types.contains(BiltiWarningType.UNUSUAL_WEIGHT_OR_PETI_3X))

        val oldDateWarning = BiltiCalculator.checkPreSaveWarnings(
            sampleBilti15a(biltiId = "very-old", biltiNo = "999", dinak = today.minusYears(2)),
            emptyList(),
            today,
        ).map { it.type }
        assertTrue(oldDateWarning.contains(BiltiWarningType.OLDER_THAN_ONE_YEAR))
    }

    @Test
    fun jaanch_surfacesBlankKulAlagDuplicateDateInvalidNumStockMinus() {
        val today = LocalDate.of(2026, 12, 24)
        val b1 = sampleBilti15a(biltiId = "j1", gulabiRakam = null, biltiNo = "777", dinak = today.plusDays(5))
        val b2 = sampleBilti15a(biltiId = "j2", biltiNo = "777", dinak = today)
        val negativeStock = listOf(
            StockEntry("a1", today.minusDays(2), "F", "X", StockType.AAYA, bd("1"), StockUnit.KG, bd("10")),
            StockEntry("l1", today.minusDays(1), "F", "X", StockType.LAGA, bd("3"), StockUnit.KG),
        )
        val types = JaanchEngine.audit(
            biltis = listOf(b1, b2),
            storedTotalsByBiltiId = mapOf("j1" to bd("99999")),
            stockEntries = negativeStock,
            rawSheetNumberErrors = listOf("j1" to "Wajan=abc"),
            today = today,
        ).map { it.type }.toSet()

        assertEquals(
            setOf(
                JaanchIssueType.PAISA_KHAALI,
                JaanchIssueType.BILTI_NO_DOHRA,
                JaanchIssueType.KUL_ALAG,
                JaanchIssueType.AJEEB_TARIKH,
                JaanchIssueType.GALAT_ANK,
                JaanchIssueType.STOCK_MINUS,
            ),
            types,
        )
    }
}
