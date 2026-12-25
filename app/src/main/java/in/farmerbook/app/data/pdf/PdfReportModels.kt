package `in`.farmerbook.app.data.pdf

import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiCalculator
import `in`.farmerbook.app.domain.GroupReportRow
import `in`.farmerbook.app.domain.KharchaCalculator
import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.KharchaSummary
import `in`.farmerbook.app.domain.KharchaType
import `in`.farmerbook.app.domain.LineType
import `in`.farmerbook.app.domain.MaalSummary
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RateUnit
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.StockBalance
import `in`.farmerbook.app.domain.StockFifoCalculator
import `in`.farmerbook.app.domain.StockHealth
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class PdfColumn(
    val title: String,
    val weight: Float,
    val alignEnd: Boolean = false,
)

data class PdfTableRow(
    val cells: List<String>,
    val numericSubtotalAmount: BigDecimal? = null,
    val isAccentNote: Boolean = false,
)

data class PdfTotalLine(
    val label: String,
    val value: String,
    val isGrandTotal: Boolean = false,
)

data class PdfReportSpec(
    val fileSlug: String,
    val businessName: String,
    val businessLogoPath: String = "",
    val reportTitle: String,
    val subtitleLines: List<String>,
    val filterLine: String = "",
    val noteLine: String = "",
    val columns: List<PdfColumn>,
    val rows: List<PdfTableRow>,
    val subtotalLabel: String = "",
    val totalLines: List<PdfTotalLine>,
    val isDemoWatermark: Boolean,
    val grandTotalAmount: BigDecimal,
    val secondaryTotalAmount: BigDecimal = BigDecimal.ZERO,
    val tertiaryTotalAmount: BigDecimal = BigDecimal.ZERO,
    val isParchi: Boolean = false,
    val footerGeneratedText: String = "",
)

data class PdfLocalizedLabels(
    val appName: String,
    val demoWatermark: String,
    val parchiTitle: String,
    val partyReportTitle: String,
    val farmReportTitle: String,
    val maalReportTitle: String,
    val dayReportTitle: String,
    val monthReportTitle: String,
    val kharchaReportTitle: String,
    val stockReportTitle: String,
    val filterLabel: (String) -> String,
    val dateLabel: (String) -> String,
    val generatedOn: (String) -> String,
    val pageLabel: (Int, Int) -> String,
    val pageSubtotal: String,
    val grandTotal: String,
    val colMaal: String,
    val colPeti: String,
    val colWajan: String,
    val colRate: String,
    val colRakam: String,
    val colName: String,
    val colEntries: String,
    val colMila: String,
    val colBaaki: String,
    val colDate: String,
    val colFarm: String,
    val colType: String,
    val colBhag: String,
    val colDetail: String,
    val colItem: String,
    val colAaya: String,
    val colLaga: String,
    val colBacha: String,
    val colValue: String,
    val colStatus: String,
    val emptyRows: String,
    val maalNoVarietyNote: String,
    val parchiRateLine: (String) -> String,
    val parchiChhatTag: String,
    val parchiAdvance: String,
    val parchiDue: String,
    val kharchaShesh: String,
    val kharchaTotalParapti: String,
    val kharchaTotalKharcha: String,
    val kharchaBikriNote: String,
    val stockUnknownRate: String,
    val typeKharcha: String,
    val typeParapti: String,
    val ratePerKg: String,
    val ratePerPeti: String,
    val partyLabel: String,
    val farmLabel: String,
    val biltiNoLabel: String,
    val grahakLabel: String,
    val noteLabel: String,
    val totalPetiLabel: String,
    val totalWeightLabel: String,
    val receivedLabel: String,
    val stockHealthKhatam: String,
    val stockHealthKam: String,
    val stockHealthTheek: String,
)

/**
 * Pure Kotlin builders turning domain objects directly into printable/shareable PDF specs.
 * Reuses BiltiCalculator, KharchaCalculator, and StockFifoCalculator so PDF totals ALWAYS
 * match on-screen totals down to the exact paisa.
 */
object PdfReportBuilders {

    private val indianDate: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun buildBiltiParchi(
        bilti: Bilti,
        businessName: String,
        businessLogoPath: String,
        isDemoMode: Boolean,
        labels: PdfLocalizedLabels,
        today: LocalDate = LocalDate.now(),
    ): PdfReportSpec {
        val summary = BiltiCalculator.summarizeBilti(bilti)
        val activeLines = bilti.lines.filter { it.haalat == RecordStatus.CHALU }

        val subtitle = buildList {
            add("${labels.partyLabel}: ${bilti.party}")
            add("${labels.farmLabel}: ${bilti.farm}")
            add("${labels.dateLabel(bilti.dinak.format(indianDate))}  |  ${labels.biltiNoLabel}: ${bilti.biltiNo.ifBlank { "-" }}")
            if (bilti.grahak.isNotBlank()) add("${labels.grahakLabel}: ${bilti.grahak}")
            if (bilti.note.isNotBlank()) add("${labels.noteLabel}: ${bilti.note}")
        }

        val rows = mutableListOf<PdfTableRow>()
        summary.maalSummaries.forEach { maal ->
            val linesForMaal = activeLines.filter { NameNormalizer.normalizeKey(it.maal) == maal.maalKey }
            linesForMaal.forEach { line ->
                val detailName = when {
                    line.prakar == LineType.CHHAT -> "${line.maal} (${labels.parchiChhatTag})"
                    line.variety.isNotBlank() -> "${line.maal} - ${line.variety}"
                    else -> line.maal
                }
                val unitLabel = if (line.rateUnit == RateUnit.KG) labels.ratePerKg else labels.ratePerPeti
                val rateStr = "${MathAndFormat.formatRateOrDash(line.rate)} $unitLabel"
                rows += PdfTableRow(
                    cells = listOf(
                        detailName,
                        line.peti?.let { MathAndFormat.formatIndianNumber(it) } ?: "-",
                        line.wajan?.let { MathAndFormat.formatIndianNumber(it) } ?: "-",
                        rateStr,
                        line.rakam?.let { MathAndFormat.formatIndianRupees(it) } ?: "-",
                    ),
                    numericSubtotalAmount = line.rakam ?: BigDecimal.ZERO,
                )
            }
            // Explicit rate summary line per crop (required by Phase 6 item 3)
            rows += PdfTableRow(
                cells = listOf(
                    "${maal.maalDisplay} — ${labels.parchiRateLine(MathAndFormat.formatRateOrDash(maal.rateExcludingChhat))}",
                    MathAndFormat.formatIndianNumber(maal.totalPeti),
                    MathAndFormat.formatIndianNumber(maal.totalWajan),
                    "",
                    MathAndFormat.formatIndianRupees(maal.totalRakam),
                ),
                numericSubtotalAmount = null,
                isAccentNote = true,
            )
        }

        val balanceLabel = if (summary.isAdvance) labels.parchiAdvance else labels.parchiDue
        val totalLines = listOf(
            PdfTotalLine(labels.totalPetiLabel, MathAndFormat.formatIndianNumber(summary.totalPeti)),
            PdfTotalLine(labels.totalWeightLabel, "${MathAndFormat.formatIndianNumber(summary.totalWajan)} kg"),
            PdfTotalLine(labels.grandTotal, MathAndFormat.formatIndianRupees(summary.totalRakam), isGrandTotal = true),
            PdfTotalLine(labels.receivedLabel, MathAndFormat.formatIndianRupees(summary.parapat)),
            PdfTotalLine(balanceLabel, MathAndFormat.formatIndianRupees(summary.baaki.abs()), isGrandTotal = true),
        )

        return PdfReportSpec(
            fileSlug = "bilti_${bilti.biltiNo.ifBlank { bilti.biltiId }.replace(Regex("[^A-Za-z0-9_-]"), "_")}",
            businessName = businessName.ifBlank { labels.appName },
            businessLogoPath = businessLogoPath,
            reportTitle = labels.parchiTitle,
            subtitleLines = subtitle,
            filterLine = "",
            columns = listOf(
                PdfColumn(labels.colMaal, 2.5f),
                PdfColumn(labels.colPeti, 0.8f, alignEnd = true),
                PdfColumn(labels.colWajan, 1.0f, alignEnd = true),
                PdfColumn(labels.colRate, 1.2f, alignEnd = true),
                PdfColumn(labels.colRakam, 1.3f, alignEnd = true),
            ),
            rows = rows,
            subtotalLabel = labels.pageSubtotal,
            totalLines = totalLines,
            isDemoWatermark = isDemoMode,
            grandTotalAmount = summary.totalRakam,
            secondaryTotalAmount = summary.parapat,
            tertiaryTotalAmount = summary.baaki,
            isParchi = true,
            footerGeneratedText = labels.generatedOn(today.format(indianDate)),
        )
    }

    fun buildGroupReport(
        title: String,
        fileSlug: String,
        rowsInput: List<GroupReportRow>,
        filterSummary: String,
        businessName: String,
        businessLogoPath: String,
        isDemoMode: Boolean,
        labels: PdfLocalizedLabels,
        today: LocalDate = LocalDate.now(),
    ): PdfReportSpec {
        var totalRakam = BigDecimal.ZERO
        var totalMila = BigDecimal.ZERO
        var totalBaaki = BigDecimal.ZERO
        var totalWajan = BigDecimal.ZERO
        var totalEntries = 0

        val rows = rowsInput.map { r ->
            totalRakam = totalRakam.add(r.totalRakam)
            totalMila = totalMila.add(r.totalParapat)
            totalBaaki = totalBaaki.add(r.totalBaaki)
            totalWajan = totalWajan.add(r.totalWajan)
            totalEntries += r.biltiCount

            val baakiText = if (r.isAdvance) {
                "${labels.parchiAdvance} ${MathAndFormat.formatIndianRupees(r.totalBaaki.abs())}"
            } else {
                MathAndFormat.formatIndianRupees(r.totalBaaki)
            }
            PdfTableRow(
                cells = listOf(
                    r.label,
                    r.biltiCount.toString(),
                    MathAndFormat.formatIndianNumber(r.totalWajan),
                    MathAndFormat.formatIndianRupees(r.totalRakam),
                    MathAndFormat.formatIndianRupees(r.totalParapat),
                    baakiText,
                ),
                numericSubtotalAmount = r.totalRakam,
            )
        }

        val balanceLabel = if (totalBaaki < BigDecimal.ZERO) labels.parchiAdvance else labels.parchiDue
        val totalLines = listOf(
            PdfTotalLine(labels.colEntries, totalEntries.toString()),
            PdfTotalLine(labels.totalWeightLabel, "${MathAndFormat.formatIndianNumber(totalWajan)} kg"),
            PdfTotalLine(labels.grandTotal, MathAndFormat.formatIndianRupees(totalRakam), isGrandTotal = true),
            PdfTotalLine(labels.colMila, MathAndFormat.formatIndianRupees(totalMila)),
            PdfTotalLine(balanceLabel, MathAndFormat.formatIndianRupees(totalBaaki.abs()), isGrandTotal = true),
        )

        return PdfReportSpec(
            fileSlug = fileSlug,
            businessName = businessName.ifBlank { labels.appName },
            businessLogoPath = businessLogoPath,
            reportTitle = title,
            subtitleLines = listOf(labels.filterLabel(filterSummary)),
            filterLine = filterSummary,
            columns = listOf(
                PdfColumn(labels.colName, 2.0f),
                PdfColumn(labels.colEntries, 0.7f, alignEnd = true),
                PdfColumn(labels.colWajan, 1.0f, alignEnd = true),
                PdfColumn(labels.colRakam, 1.2f, alignEnd = true),
                PdfColumn(labels.colMila, 1.1f, alignEnd = true),
                PdfColumn(labels.colBaaki, 1.2f, alignEnd = true),
            ),
            rows = rows,
            subtotalLabel = labels.pageSubtotal,
            totalLines = totalLines,
            isDemoWatermark = isDemoMode,
            grandTotalAmount = totalRakam,
            secondaryTotalAmount = totalMila,
            tertiaryTotalAmount = totalBaaki,
            footerGeneratedText = labels.generatedOn(today.format(indianDate)),
        )
    }

    /**
     * Maal report strictly aggregates by crop (NO separate Variety or Chhat names!).
     */
    fun buildMaalReport(
        maalRows: List<MaalSummary>,
        filterSummary: String,
        businessName: String,
        businessLogoPath: String,
        isDemoMode: Boolean,
        labels: PdfLocalizedLabels,
        today: LocalDate = LocalDate.now(),
    ): PdfReportSpec {
        var totalPeti = BigDecimal.ZERO
        var totalWajan = BigDecimal.ZERO
        var totalRakam = BigDecimal.ZERO

        val rows = maalRows.map { m ->
            totalPeti = totalPeti.add(m.totalPeti)
            totalWajan = totalWajan.add(m.totalWajan)
            totalRakam = totalRakam.add(m.totalRakam)

            // Intentionally ONLY maalDisplay (never variety or chhat)
            PdfTableRow(
                cells = listOf(
                    m.maalDisplay,
                    MathAndFormat.formatIndianNumber(m.totalPeti),
                    MathAndFormat.formatIndianNumber(m.totalWajan),
                    MathAndFormat.formatRateOrDash(m.rateExcludingChhat),
                    MathAndFormat.formatIndianRupees(m.totalRakam),
                ),
                numericSubtotalAmount = m.totalRakam,
            )
        }

        return PdfReportSpec(
            fileSlug = "maal_report",
            businessName = businessName.ifBlank { labels.appName },
            businessLogoPath = businessLogoPath,
            reportTitle = labels.maalReportTitle,
            subtitleLines = listOf(labels.filterLabel(filterSummary)),
            filterLine = filterSummary,
            noteLine = labels.maalNoVarietyNote,
            columns = listOf(
                PdfColumn(labels.colMaal, 2.2f),
                PdfColumn(labels.colPeti, 0.9f, alignEnd = true),
                PdfColumn(labels.colWajan, 1.1f, alignEnd = true),
                PdfColumn(labels.colRate, 1.0f, alignEnd = true),
                PdfColumn(labels.colRakam, 1.3f, alignEnd = true),
            ),
            rows = rows,
            subtotalLabel = labels.pageSubtotal,
            totalLines = listOf(
                PdfTotalLine(labels.totalPetiLabel, MathAndFormat.formatIndianNumber(totalPeti)),
                PdfTotalLine(labels.totalWeightLabel, "${MathAndFormat.formatIndianNumber(totalWajan)} kg"),
                PdfTotalLine(labels.grandTotal, MathAndFormat.formatIndianRupees(totalRakam), isGrandTotal = true),
            ),
            isDemoWatermark = isDemoMode,
            grandTotalAmount = totalRakam,
            secondaryTotalAmount = totalWajan,
            tertiaryTotalAmount = totalPeti,
            footerGeneratedText = labels.generatedOn(today.format(indianDate)),
        )
    }

    fun buildKharchaReport(
        summary: KharchaSummary,
        filterSummary: String,
        businessName: String,
        businessLogoPath: String,
        isDemoMode: Boolean,
        labels: PdfLocalizedLabels,
        today: LocalDate = LocalDate.now(),
    ): PdfReportSpec {
        val rows = summary.manualAndAutoRows.map { e: KharchaEntry ->
            val typeStr = if (e.tarah == KharchaType.PARAPTI) labels.typeParapti else labels.typeKharcha
            val signedSubtotal = if (e.tarah == KharchaType.PARAPTI) e.rakam else e.rakam.negate()
            val prefix = if (e.tarah == KharchaType.PARAPTI) "+ " else "- "
            PdfTableRow(
                cells = listOf(
                    e.dinak.format(indianDate),
                    e.farm,
                    typeStr,
                    e.bhag,
                    e.vivaran,
                    prefix + MathAndFormat.formatIndianRupees(e.rakam),
                ),
                numericSubtotalAmount = signedSubtotal,
            )
        }

        return PdfReportSpec(
            fileSlug = "kharcha_report",
            businessName = businessName.ifBlank { labels.appName },
            businessLogoPath = businessLogoPath,
            reportTitle = labels.kharchaReportTitle,
            subtitleLines = listOf(labels.filterLabel(filterSummary)),
            filterLine = filterSummary,
            noteLine = labels.kharchaBikriNote,
            columns = listOf(
                PdfColumn(labels.colDate, 1.0f),
                PdfColumn(labels.colFarm, 1.1f),
                PdfColumn(labels.colType, 0.85f),
                PdfColumn(labels.colBhag, 1.1f),
                PdfColumn(labels.colDetail, 1.65f),
                PdfColumn(labels.colRakam, 1.1f, alignEnd = true),
            ),
            rows = rows,
            subtotalLabel = labels.pageSubtotal,
            totalLines = listOf(
                PdfTotalLine(labels.kharchaTotalParapti, MathAndFormat.formatIndianRupees(summary.totalParapti)),
                PdfTotalLine(labels.kharchaTotalKharcha, MathAndFormat.formatIndianRupees(summary.totalKharcha)),
                PdfTotalLine(labels.grandTotal, "${labels.kharchaShesh}: ${MathAndFormat.formatIndianRupees(summary.shesh)}", isGrandTotal = true),
            ),
            isDemoWatermark = isDemoMode,
            grandTotalAmount = summary.shesh,
            secondaryTotalAmount = summary.totalParapti,
            tertiaryTotalAmount = summary.totalKharcha,
            footerGeneratedText = labels.generatedOn(today.format(indianDate)),
        )
    }

    fun buildStockReport(
        balances: List<StockBalance>,
        filterSummary: String,
        businessName: String,
        businessLogoPath: String,
        isDemoMode: Boolean,
        labels: PdfLocalizedLabels,
        today: LocalDate = LocalDate.now(),
    ): PdfReportSpec {
        var totalValue = BigDecimal.ZERO
        var totalUsedCost = BigDecimal.ZERO

        val rows = balances.map { bal ->
            if (bal.bachaValue != null) totalValue = totalValue.add(bal.bachaValue)
            if (bal.lagaValue != null) totalUsedCost = totalUsedCost.add(bal.lagaValue)
            val statusStr = when (bal.health) {
                StockHealth.KHATAM -> labels.stockHealthKhatam
                StockHealth.KAM -> labels.stockHealthKam
                StockHealth.THEEK -> labels.stockHealthTheek
            }
            val valueStr = bal.bachaValue?.let { MathAndFormat.formatIndianRupees(it) } ?: labels.stockUnknownRate
            PdfTableRow(
                cells = listOf(
                    bal.naamDisplay,
                    bal.farmDisplay,
                    "${bal.aayaQty.stripTrailingZeros().toPlainString()} ${bal.displayUnit.code}",
                    "${bal.lagaQty.stripTrailingZeros().toPlainString()} ${bal.displayUnit.code}",
                    "${bal.bachaQty.stripTrailingZeros().toPlainString()} ${bal.displayUnit.code}",
                    valueStr,
                    statusStr,
                ),
                numericSubtotalAmount = bal.bachaValue ?: BigDecimal.ZERO,
            )
        }

        return PdfReportSpec(
            fileSlug = "stock_report",
            businessName = businessName.ifBlank { labels.appName },
            businessLogoPath = businessLogoPath,
            reportTitle = labels.stockReportTitle,
            subtitleLines = listOf(labels.filterLabel(filterSummary)),
            filterLine = filterSummary,
            columns = listOf(
                PdfColumn(labels.colItem, 1.5f),
                PdfColumn(labels.colFarm, 1.1f),
                PdfColumn(labels.colAaya, 0.85f, alignEnd = true),
                PdfColumn(labels.colLaga, 0.85f, alignEnd = true),
                PdfColumn(labels.colBacha, 0.85f, alignEnd = true),
                PdfColumn(labels.colValue, 1.05f, alignEnd = true),
                PdfColumn(labels.colStatus, 0.8f, alignEnd = true),
            ),
            rows = rows,
            subtotalLabel = labels.pageSubtotal,
            totalLines = listOf(
                PdfTotalLine(labels.colLaga, MathAndFormat.formatIndianRupees(totalUsedCost)),
                PdfTotalLine(labels.grandTotal, MathAndFormat.formatIndianRupees(totalValue), isGrandTotal = true),
            ),
            isDemoWatermark = isDemoMode,
            grandTotalAmount = totalValue,
            secondaryTotalAmount = totalUsedCost,
            footerGeneratedText = labels.generatedOn(today.format(indianDate)),
        )
    }
}
