package `in`.farmerbook.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

data class MaalSummary(
    val maalKey: String,
    val maalDisplay: String,
    val totalPeti: BigDecimal,
    val totalWajan: BigDecimal,
    val totalRakam: BigDecimal,
    /**
     * Weighted average rate from non-CHHAT VARIETY lines ONLY where rakam != null AND wajan > 0.
     * CHHAT is NEVER included in the main Maal rate.
     */
    val rateExcludingChhat: BigDecimal?,
    val pendingAmountLineCount: Int,
)

data class BiltiSummary(
    val biltiId: String,
    val totalPeti: BigDecimal,
    val totalWajan: BigDecimal,
    val totalRakam: BigDecimal,
    val parapat: BigDecimal,
    val baaki: BigDecimal, // positive = due, negative = advance
    val isAdvance: Boolean,
    val pendingAmountLineCount: Int,
    val maalSummaries: List<MaalSummary>,
)

data class GroupReportRow(
    val key: String,
    val label: String,
    val biltiCount: Int,
    val totalPeti: BigDecimal,
    val totalWajan: BigDecimal,
    val totalRakam: BigDecimal,
    val totalParapat: BigDecimal,
    val totalBaaki: BigDecimal,
    val isAdvance: Boolean,
    val pendingAmountLineCount: Int,
)

data class LineCalculationResult(
    val rate: BigDecimal?,
    val rakam: BigDecimal?,
    /**
     * Populated when the user previously typed rakam manually and then modified rate/peti/wajan.
     * UI asks "Rakam bhi badlein?" instead of silently overwriting.
     */
    val askUpdateRakamTo: BigDecimal? = null,
)

enum class BiltiWarningType {
    DUPLICATE_BILTI_NO_IN_FARM,
    RAKAM_EQUALS_WAJAN_OVER_100,
    PARAPAT_GREATER_THAN_TOTAL,
    FUTURE_DATE,
    OLDER_THAN_ONE_YEAR,
    UNUSUAL_WEIGHT_OR_PETI_3X,
}

data class BiltiWarning(
    val type: BiltiWarningType,
    val existingBiltiId: String? = null,
    val detailMaal: String? = null,
)

/**
 * Implements every rule in Section 5 & Section 6 of the FarmerBook spec.
 */
object BiltiCalculator {

    private val ONE_HUNDRED = BigDecimal("100")
    private val THREE = BigDecimal("3")

    /**
     * Calculates a single line's rate/rakam based on RateUnit.
     * Preserves "Rakam hi sach hai": if rakamManuallyEdited is true, never auto-overwrites rakam.
     */
    fun calculateLineFromRate(
        peti: BigDecimal?,
        wajan: BigDecimal?,
        rate: BigDecimal?,
        rateUnit: RateUnit,
        existingRakam: BigDecimal?,
        rakamManuallyEdited: Boolean,
    ): LineCalculationResult {
        val qty = if (rateUnit == RateUnit.KG) wajan else peti
        if (rate == null || qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            return LineCalculationResult(rate = rate, rakam = existingRakam)
        }
        val computedRakam = MathAndFormat.roundMoney(rate.multiply(qty))
        return if (rakamManuallyEdited && existingRakam != null && existingRakam.compareTo(computedRakam) != 0) {
            LineCalculationResult(
                rate = rate,
                rakam = existingRakam,
                askUpdateRakamTo = computedRakam,
            )
        } else {
            LineCalculationResult(rate = rate, rakam = computedRakam)
        }
    }

    /**
     * Derives rate when user only enters Rakam: Rate = Rakam / Wajan (for KG) or Rakam / Peti (for PETI).
     * Returns null rate ("-") when divisor is missing or 0 — never crashes.
     */
    fun calculateRateFromRakam(
        peti: BigDecimal?,
        wajan: BigDecimal?,
        rakam: BigDecimal?,
        rateUnit: RateUnit,
    ): BigDecimal? {
        if (rakam == null) return null
        val divisor = if (rateUnit == RateUnit.KG) wajan else peti
        if (divisor == null || divisor.compareTo(BigDecimal.ZERO) <= 0) return null
        return MathAndFormat.safeDivide(rakam, divisor)
    }

    /**
     * Summarizes a single Bilti strictly ignoring KACHRA lines.
     * Keeps stored `rakam` as truth (never recalculates rakam from rate!).
     */
    fun summarizeBilti(bilti: Bilti): BiltiSummary {
        val activeLines = bilti.lines.filter { it.haalat == RecordStatus.CHALU }

        val grouped = LinkedHashMap<String, MutableList<BiltiLine>>()
        for (line in activeLines) {
            val key = NameNormalizer.normalizeKey(line.maal)
            if (key.isEmpty()) continue
            grouped.getOrPut(key) { mutableListOf() }.add(line)
        }

        val maalSummaries = grouped.entries.map { (key, lines) ->
            val display = NameNormalizer.cleanDisplay(lines.first().maal)
            var petiSum = BigDecimal.ZERO
            var wajanSum = BigDecimal.ZERO
            var rakamSum = BigDecimal.ZERO
            var pendingCount = 0

            // Rate numerator/denominator ONLY from non-CHHAT VARIETY lines with filled rakam & wajan > 0
            var varietyRakamForRate = BigDecimal.ZERO
            var varietyWajanForRate = BigDecimal.ZERO

            for (line in lines) {
                if (line.peti != null) petiSum = petiSum.add(line.peti)
                if (line.wajan != null) wajanSum = wajanSum.add(line.wajan)
                if (line.rakam != null) {
                    rakamSum = rakamSum.add(line.rakam)
                } else {
                    pendingCount++
                }

                if (
                    line.prakar == LineType.VARIETY &&
                    line.rakam != null &&
                    line.wajan != null &&
                    line.wajan.compareTo(BigDecimal.ZERO) > 0
                ) {
                    varietyRakamForRate = varietyRakamForRate.add(line.rakam)
                    varietyWajanForRate = varietyWajanForRate.add(line.wajan)
                }
            }

            MaalSummary(
                maalKey = key,
                maalDisplay = display,
                totalPeti = petiSum.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it },
                totalWajan = wajanSum.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it },
                totalRakam = MathAndFormat.roundMoney(rakamSum),
                rateExcludingChhat = MathAndFormat.safeDivide(varietyRakamForRate, varietyWajanForRate),
                pendingAmountLineCount = pendingCount,
            )
        }

        var totalPeti = BigDecimal.ZERO
        var totalWajan = BigDecimal.ZERO
        var totalRakam = BigDecimal.ZERO
        var pendingTotal = 0
        for (m in maalSummaries) {
            totalPeti = totalPeti.add(m.totalPeti)
            totalWajan = totalWajan.add(m.totalWajan)
            totalRakam = totalRakam.add(m.totalRakam)
            pendingTotal += m.pendingAmountLineCount
        }
        val roundedTotal = MathAndFormat.roundMoney(totalRakam)
        val parapat = MathAndFormat.roundMoney(bilti.parapat ?: BigDecimal.ZERO)
        val baaki = MathAndFormat.roundMoney(roundedTotal.subtract(parapat))

        return BiltiSummary(
            biltiId = bilti.biltiId,
            totalPeti = totalPeti,
            totalWajan = totalWajan,
            totalRakam = roundedTotal,
            parapat = parapat,
            baaki = baaki,
            isAdvance = baaki.compareTo(BigDecimal.ZERO) < 0,
            pendingAmountLineCount = pendingTotal,
            maalSummaries = maalSummaries,
        )
    }

    /**
     * Report strictly by MAIN MAAL ONLY. Variety and Chhat names never appear as Maal rows.
     * Excludes KACHRA biltis and KACHRA lines.
     */
    fun reportByMaal(biltis: List<Bilti>): List<MaalSummary> {
        val activeBiltis = biltis.filter { it.haalat == RecordStatus.CHALU }
        val linesByMaal = LinkedHashMap<String, MutableList<BiltiLine>>()

        for (bilti in activeBiltis) {
            for (line in bilti.lines) {
                if (line.haalat != RecordStatus.CHALU) continue
                val key = NameNormalizer.normalizeKey(line.maal)
                if (key.isEmpty()) continue
                linesByMaal.getOrPut(key) { mutableListOf() }.add(line)
            }
        }

        return linesByMaal.entries.map { (key, lines) ->
            var petiSum = BigDecimal.ZERO
            var wajanSum = BigDecimal.ZERO
            var rakamSum = BigDecimal.ZERO
            var pendingCount = 0
            var varietyRakamForRate = BigDecimal.ZERO
            var varietyWajanForRate = BigDecimal.ZERO

            for (line in lines) {
                if (line.peti != null) petiSum = petiSum.add(line.peti)
                if (line.wajan != null) wajanSum = wajanSum.add(line.wajan)
                if (line.rakam != null) {
                    rakamSum = rakamSum.add(line.rakam)
                } else {
                    pendingCount++
                }
                if (
                    line.prakar == LineType.VARIETY &&
                    line.rakam != null &&
                    line.wajan != null &&
                    line.wajan.compareTo(BigDecimal.ZERO) > 0
                ) {
                    varietyRakamForRate = varietyRakamForRate.add(line.rakam)
                    varietyWajanForRate = varietyWajanForRate.add(line.wajan)
                }
            }

            MaalSummary(
                maalKey = key,
                maalDisplay = NameNormalizer.cleanDisplay(lines.first().maal),
                totalPeti = petiSum,
                totalWajan = wajanSum,
                totalRakam = MathAndFormat.roundMoney(rakamSum),
                rateExcludingChhat = MathAndFormat.safeDivide(varietyRakamForRate, varietyWajanForRate),
                pendingAmountLineCount = pendingCount,
            )
        }.sortedByDescending { it.totalRakam }
    }

    /**
     * Aggregations for Party, Farm, Day, and Month strictly use Bilti totals so multi-crop biltis
     * are NEVER double-counted. Excludes KACHRA biltis.
     */
    fun reportByParty(biltis: List<Bilti>): List<GroupReportRow> =
        aggregateBiltis(biltis, keySelector = { NameNormalizer.normalizeKey(it.party) }, labelSelector = { NameNormalizer.cleanDisplay(it.party) })

    fun reportByFarm(biltis: List<Bilti>): List<GroupReportRow> =
        aggregateBiltis(biltis, keySelector = { NameNormalizer.normalizeKey(it.farm) }, labelSelector = { NameNormalizer.cleanDisplay(it.farm) })

    fun reportByDay(biltis: List<Bilti>): List<GroupReportRow> =
        aggregateBiltis(biltis, keySelector = { it.dinak.toString() }, labelSelector = { it.dinak.toString() })
            .sortedByDescending { it.key }

    fun reportByMonth(biltis: List<Bilti>): List<GroupReportRow> =
        aggregateBiltis(
            biltis,
            keySelector = { YearMonth.from(it.dinak).toString() },
            labelSelector = { YearMonth.from(it.dinak).toString() },
        ).sortedByDescending { it.key }

    private fun aggregateBiltis(
        biltis: List<Bilti>,
        keySelector: (Bilti) -> String,
        labelSelector: (Bilti) -> String,
    ): List<GroupReportRow> {
        val activeBiltis = biltis.filter { it.haalat == RecordStatus.CHALU }
        val grouped = LinkedHashMap<String, MutableList<Pair<Bilti, BiltiSummary>>>()

        for (bilti in activeBiltis) {
            val key = keySelector(bilti)
            if (key.isEmpty()) continue
            grouped.getOrPut(key) { mutableListOf() }.add(bilti to summarizeBilti(bilti))
        }

        return grouped.entries.map { (key, pairs) ->
            var peti = BigDecimal.ZERO
            var wajan = BigDecimal.ZERO
            var rakam = BigDecimal.ZERO
            var parapat = BigDecimal.ZERO
            var pending = 0

            for ((_, summary) in pairs) {
                peti = peti.add(summary.totalPeti)
                wajan = wajan.add(summary.totalWajan)
                rakam = rakam.add(summary.totalRakam)
                parapat = parapat.add(summary.parapat)
                pending += summary.pendingAmountLineCount
            }
            val roundedRakam = MathAndFormat.roundMoney(rakam)
            val roundedParapat = MathAndFormat.roundMoney(parapat)
            val baaki = MathAndFormat.roundMoney(roundedRakam.subtract(roundedParapat))

            GroupReportRow(
                key = key,
                label = labelSelector(pairs.first().first),
                biltiCount = pairs.size,
                totalPeti = peti,
                totalWajan = wajan,
                totalRakam = roundedRakam,
                totalParapat = roundedParapat,
                totalBaaki = baaki,
                isAdvance = baaki.compareTo(BigDecimal.ZERO) < 0,
                pendingAmountLineCount = pending,
            )
        }.sortedByDescending { it.totalRakam }
    }

    /**
     * Indian Financial Year: 1 April to 31 March.
     */
    fun financialYearBounds(reference: LocalDate): Pair<LocalDate, LocalDate> {
        val startYear = if (reference.monthValue >= 4) reference.year else reference.year - 1
        return LocalDate.of(startYear, 4, 1) to LocalDate.of(startYear + 1, 3, 31)
    }

    /**
     * Non-blocking pre-save warnings defined in Section 5.
     */
    fun checkPreSaveWarnings(
        candidate: Bilti,
        existingBiltis: List<Bilti>,
        today: LocalDate,
    ): List<BiltiWarning> {
        val warnings = mutableListOf<BiltiWarning>()
        val summary = summarizeBilti(candidate)
        val activeOthers = existingBiltis.filter {
            it.haalat == RecordStatus.CHALU && it.biltiId != candidate.biltiId
        }

        val cleanNo = NameNormalizer.normalizeKey(candidate.biltiNo)
        val cleanFarm = NameNormalizer.normalizeKey(candidate.farm)
        if (cleanNo.isNotEmpty() && cleanFarm.isNotEmpty()) {
            val dup = activeOthers.firstOrNull {
                NameNormalizer.normalizeKey(it.biltiNo) == cleanNo &&
                    NameNormalizer.normalizeKey(it.farm) == cleanFarm
            }
            if (dup != null) {
                warnings.add(
                    BiltiWarning(BiltiWarningType.DUPLICATE_BILTI_NO_IN_FARM, existingBiltiId = dup.biltiId)
                )
            }
        }

        if (
            summary.totalRakam.compareTo(ONE_HUNDRED) > 0 &&
            summary.totalWajan.compareTo(ONE_HUNDRED) > 0 &&
            summary.totalRakam.compareTo(summary.totalWajan) == 0
        ) {
            warnings.add(BiltiWarning(BiltiWarningType.RAKAM_EQUALS_WAJAN_OVER_100))
        }

        if (summary.parapat.compareTo(summary.totalRakam) > 0) {
            warnings.add(BiltiWarning(BiltiWarningType.PARAPAT_GREATER_THAN_TOTAL))
        }

        if (candidate.dinak.isAfter(today)) {
            warnings.add(BiltiWarning(BiltiWarningType.FUTURE_DATE))
        } else if (candidate.dinak.isBefore(today.minusYears(1))) {
            warnings.add(BiltiWarning(BiltiWarningType.OLDER_THAN_ONE_YEAR))
        }

        // Check 3x deviation from average weight per peti / total weight for same Maal
        val historicalByMaal = mutableMapOf<String, MutableList<BigDecimal>>()
        for (other in activeOthers) {
            val os = summarizeBilti(other)
            for (ms in os.maalSummaries) {
                if (ms.totalWajan.compareTo(BigDecimal.ZERO) > 0) {
                    historicalByMaal.getOrPut(ms.maalKey) { mutableListOf() }.add(ms.totalWajan)
                }
            }
        }

        for (ms in summary.maalSummaries) {
            val history = historicalByMaal[ms.maalKey].orEmpty()
            if (history.isEmpty() || ms.totalWajan.compareTo(BigDecimal.ZERO) <= 0) continue
            val avg = history.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
                .divide(BigDecimal.valueOf(history.size.toLong()), 2, MathAndFormat.ROUNDING)
            if (avg.compareTo(BigDecimal.ZERO) <= 0) continue
            val high = avg.multiply(THREE)
            val low = avg.divide(THREE, 2, MathAndFormat.ROUNDING)
            if (ms.totalWajan.compareTo(high) > 0 || ms.totalWajan.compareTo(low) < 0) {
                warnings.add(
                    BiltiWarning(
                        type = BiltiWarningType.UNUSUAL_WEIGHT_OR_PETI_3X,
                        detailMaal = ms.maalDisplay,
                    )
                )
            }
        }

        return warnings
    }
}
