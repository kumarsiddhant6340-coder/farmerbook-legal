package `in`.farmerbook.app.domain

import java.math.BigDecimal

data class KharchaSummary(
    val totalKharcha: BigDecimal,
    val totalParapti: BigDecimal,
    val shesh: BigDecimal, // Parapti - Kharcha (Bikri never included here)
    val autoStockRows: List<KharchaEntry>,
    val manualAndAutoRows: List<KharchaEntry>,
    val hasUnknownStockCost: Boolean,
)

/**
 * Implements Section 7 Kharcha rules:
 * - Shesh = Parapti - Kharcha (completely separate from Bikri).
 * - LAGA stock cost automatically appears under "Dawa aur Khad" with "[stock se]" as virtual rows;
 *   never persisted into the Kharcha Sheet tab.
 */
object KharchaCalculator {

    fun isDawaKhadBhag(bhag: String): Boolean {
        val key = NameNormalizer.normalizeKey(bhag)
        return key == NameNormalizer.normalizeKey(DefaultMasterLists.DAWA_KHAD_BHAG) ||
            key.contains("dawa") && key.contains("khad")
    }

    fun summarize(
        manualEntries: List<KharchaEntry>,
        stockBalances: List<StockBalance>,
        stockTagLabel: String = "[stock se]",
    ): KharchaSummary {
        val activeManual = manualEntries.filter { it.haalat == RecordStatus.CHALU }

        val autoStockRows = mutableListOf<KharchaEntry>()
        var hasUnknownStockCost = false

        for (bal in stockBalances) {
            for (lot in bal.usedLots) {
                if (lot.cost == null) {
                    hasUnknownStockCost = true
                    continue
                }
                if (lot.cost.compareTo(BigDecimal.ZERO) > 0) {
                    autoStockRows.add(
                        KharchaEntry(
                            id = "stock-auto-${lot.lagaEntryId}",
                            dinak = lot.dinak,
                            farm = lot.farm,
                            tarah = KharchaType.KHARCHA,
                            bhag = DefaultMasterLists.DAWA_KHAD_BHAG,
                            vivaran = "${lot.naam} $stockTagLabel",
                            rakam = lot.cost,
                            haalat = RecordStatus.CHALU,
                            isFromStock = true,
                        )
                    )
                }
            }
        }

        val allRows = (activeManual + autoStockRows).sortedByDescending { it.dinak }
        var totalKharcha = BigDecimal.ZERO
        var totalParapti = BigDecimal.ZERO
        for (row in allRows) {
            if (row.tarah == KharchaType.KHARCHA) {
                totalKharcha = totalKharcha.add(row.rakam)
            } else {
                totalParapti = totalParapti.add(row.rakam)
            }
        }

        val roundedKharcha = MathAndFormat.roundMoney(totalKharcha)
        val roundedParapti = MathAndFormat.roundMoney(totalParapti)
        return KharchaSummary(
            totalKharcha = roundedKharcha,
            totalParapti = roundedParapti,
            shesh = MathAndFormat.roundMoney(roundedParapti.subtract(roundedKharcha)),
            autoStockRows = autoStockRows,
            manualAndAutoRows = allRows,
            hasUnknownStockCost = hasUnknownStockCost,
        )
    }
}
