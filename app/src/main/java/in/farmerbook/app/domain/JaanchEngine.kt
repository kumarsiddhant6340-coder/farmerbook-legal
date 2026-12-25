package `in`.farmerbook.app.domain

import java.math.BigDecimal
import java.time.LocalDate

enum class JaanchIssueType {
    PAISA_KHAALI,
    BILTI_NO_DOHRA,
    KUL_ALAG,
    AJEEB_TARIKH,
    GALAT_ANK,
    STOCK_MINUS,
}

data class JaanchIssue(
    val type: JaanchIssueType,
    val recordId: String,
    val detail: String,
)

/**
 * Pure Kotlin audit engine for the Jaanch screen.
 * Surfaces problems without auto-mutating any user data.
 */
object JaanchEngine {

    fun audit(
        biltis: List<Bilti>,
        storedTotalsByBiltiId: Map<String, BigDecimal> = emptyMap(),
        stockEntries: List<StockEntry> = emptyList(),
        rawSheetNumberErrors: List<Pair<String, String>> = emptyList(),
        today: LocalDate,
    ): List<JaanchIssue> {
        val issues = mutableListOf<JaanchIssue>()
        val activeBiltis = biltis.filter { it.haalat == RecordStatus.CHALU }

        // Blank rakam
        for (bilti in activeBiltis) {
            val summary = BiltiCalculator.summarizeBilti(bilti)
            if (summary.pendingAmountLineCount > 0) {
                issues.add(
                    JaanchIssue(
                        type = JaanchIssueType.PAISA_KHAALI,
                        recordId = bilti.biltiId,
                        detail = "${bilti.party} (${bilti.biltiNo.ifBlank { bilti.dinak.toString() }})",
                    )
                )
            }

            // Unusual dates
            if (bilti.dinak.isAfter(today) || bilti.dinak.isBefore(today.minusYears(1))) {
                issues.add(
                    JaanchIssue(
                        type = JaanchIssueType.AJEEB_TARIKH,
                        recordId = bilti.biltiId,
                        detail = bilti.dinak.toString(),
                    )
                )
            }

            // Stored sheet total mismatch vs summed lines
            val storedTotal = storedTotalsByBiltiId[bilti.biltiId]
            if (storedTotal != null && MathAndFormat.roundMoney(storedTotal).compareTo(summary.totalRakam) != 0) {
                issues.add(
                    JaanchIssue(
                        type = JaanchIssueType.KUL_ALAG,
                        recordId = bilti.biltiId,
                        detail = "${MathAndFormat.formatIndianRupees(storedTotal)} vs ${MathAndFormat.formatIndianRupees(summary.totalRakam)}",
                    )
                )
            }
        }

        // Duplicate Bilti No within same Farm
        val byFarmAndNo = activeBiltis
            .filter { it.biltiNo.isNotBlank() && it.farm.isNotBlank() }
            .groupBy { NameNormalizer.normalizeKey(it.farm) to NameNormalizer.normalizeKey(it.biltiNo) }
        for ((_, dups) in byFarmAndNo) {
            if (dups.size > 1) {
                for (d in dups) {
                    issues.add(
                        JaanchIssue(
                            type = JaanchIssueType.BILTI_NO_DOHRA,
                            recordId = d.biltiId,
                            detail = "${d.farm} / ${d.biltiNo}",
                        )
                    )
                }
            }
        }

        // Raw Sheet invalid number cells (e.g. "abc" in Wajan)
        for ((recordId, detail) in rawSheetNumberErrors) {
            issues.add(
                JaanchIssue(
                    type = JaanchIssueType.GALAT_ANK,
                    recordId = recordId,
                    detail = detail,
                )
            )
        }

        // Negative stock balances after historical edits
        for (bal in StockFifoCalculator.calculateBalances(stockEntries)) {
            if (bal.isNegative) {
                issues.add(
                    JaanchIssue(
                        type = JaanchIssueType.STOCK_MINUS,
                        recordId = "${bal.farmKey}:${bal.naamKey}",
                        detail = "${bal.farmDisplay} / ${bal.naamDisplay}: ${bal.bachaQty} ${bal.displayUnit.code}",
                    )
                )
            }
        }

        return issues
    }
}
