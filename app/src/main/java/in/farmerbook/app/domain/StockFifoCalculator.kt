package `in`.farmerbook.app.domain

import java.math.BigDecimal
import java.time.LocalDate

data class QuantityResult(
    val amount: BigDecimal,
    val displayUnit: StockUnit,
)

data class StockBalance(
    val farmKey: String,
    val farmDisplay: String,
    val naamKey: String,
    val naamDisplay: String,
    val unitFamily: StockUnitFamily,
    val displayUnit: StockUnit,
    val aayaQty: BigDecimal,
    val lagaQty: BigDecimal,
    val bachaQty: BigDecimal,
    /** null when any consumed lot had an unknown (blank) rate — NEVER treated as 0. */
    val lagaValue: BigDecimal?,
    /** null when any remaining lot has an unknown (blank) rate. */
    val bachaValue: BigDecimal?,
    val hasUnknownCost: Boolean,
    val isNegative: Boolean,
    val health: StockHealth,
    val usedLots: List<FifoConsumption>,
    val lowStockThresholdBase: BigDecimal? = null,
)

data class FifoConsumption(
    val lagaEntryId: String,
    val dinak: LocalDate,
    val farm: String,
    val naam: String,
    val consumedBaseQty: BigDecimal,
    val cost: BigDecimal?, // null when source AAYA rate was blank ("pata nahi")
)

data class LagaValidationResult(
    val isAllowed: Boolean,
    val availableBaseQty: BigDecimal,
    val displayUnit: StockUnit,
    val availableDisplayQty: BigDecimal,
)

private data class FifoLot(
    var remainingBaseQty: BigDecimal,
    val ratePerBaseUnit: BigDecimal?, // null when rate unknown
)

/**
 * Implements Section 8 Stock & FIFO rules:
 * - kg <-> gram (1000) and ltr <-> ml (1000) ONLY; never mixes incompatible units.
 * - Per Farm + Naam (+ unitFamily) FIFO ledger.
 * - Same date ordering: AAYA comes before LAGA.
 * - Unknown rate stays null ("pata nahi"), never 0.
 * - Historical edits resulting in negative balance are surfaced transparently (isNegative = true).
 */
object StockFifoCalculator {

    private val LOW_STOCK_RATIO = BigDecimal("0.20")

    fun canCombine(a: StockUnit, b: StockUnit): Boolean = a.family == b.family

    fun toBaseQty(qty: BigDecimal, unit: StockUnit): BigDecimal =
        qty.multiply(unit.toBaseFactor)

    fun fromBaseQty(baseQty: BigDecimal, targetUnit: StockUnit): BigDecimal =
        baseQty.divide(targetUnit.toBaseFactor, 4, MathAndFormat.ROUNDING)
            .stripTrailingZeros()
            .let { if (it.scale() < 0) it.setScale(0) else it }

    /**
     * Adds two quantities ONLY if their units belong to the same compatible family
     * (e.g. 1 ltr + 500 ml = 1.5 ltr). Returns null if incompatible (e.g. 1 packet + 1 kg).
     */
    fun addCompatible(
        qty1: BigDecimal,
        unit1: StockUnit,
        qty2: BigDecimal,
        unit2: StockUnit,
    ): QuantityResult? {
        if (!canCombine(unit1, unit2)) return null
        val totalBase = toBaseQty(qty1, unit1).add(toBaseQty(qty2, unit2))
        val targetUnit = preferredDisplayUnit(unit1.family, totalBase)
        return QuantityResult(
            amount = fromBaseQty(totalBase, targetUnit),
            displayUnit = targetUnit,
        )
    }

    private fun preferredDisplayUnit(family: StockUnitFamily, baseQty: BigDecimal): StockUnit =
        when (family) {
            StockUnitFamily.MASS -> if (baseQty.abs() >= BigDecimal("1000")) StockUnit.KG else StockUnit.GRAM
            StockUnitFamily.VOLUME -> if (baseQty.abs() >= BigDecimal("1000")) StockUnit.LTR else StockUnit.ML
            StockUnitFamily.PACKET -> StockUnit.PACKET
            StockUnitFamily.BORI -> StockUnit.BORI
            StockUnitFamily.PIECE -> StockUnit.PIECE
            StockUnitFamily.DABBA -> StockUnit.DABBA
        }

    fun groupKey(farm: String, naam: String, family: StockUnitFamily): String =
        "${NameNormalizer.normalizeKey(farm)}|${NameNormalizer.normalizeKey(naam)}|${family.name}"

    fun calculateBalances(
        entries: List<StockEntry>,
        customThresholdsByGroupKey: Map<String, BigDecimal> = emptyMap(),
    ): List<StockBalance> {
        val active = entries.filter { it.haalat == RecordStatus.CHALU }

        val grouped = LinkedHashMap<Triple<String, String, StockUnitFamily>, MutableList<StockEntry>>()
        for (entry in active) {
            val key = Triple(
                NameNormalizer.normalizeKey(entry.farm),
                NameNormalizer.normalizeKey(entry.naam),
                entry.unit.family,
            )
            grouped.getOrPut(key) { mutableListOf() }.add(entry)
        }

        return grouped.entries.map { (key, list) ->
            val (farmKey, naamKey, family) = key
            val sorted = list.sortedWith(
                compareBy<StockEntry> { it.dinak }
                    .thenBy { if (it.tarah == StockType.AAYA) 0 else 1 }
                    .thenBy { it.id }
            )

            val lots = ArrayDeque<FifoLot>()
            val consumptions = mutableListOf<FifoConsumption>()
            var totalAayaBase = BigDecimal.ZERO
            var totalLagaBase = BigDecimal.ZERO
            var lagaValueSum = BigDecimal.ZERO
            var hasUnknownLagaCost = false
            var lastAayaBase = BigDecimal.ZERO
            var userThresholdBase: BigDecimal? = customThresholdsByGroupKey["$farmKey|$naamKey|${family.name}"]

            for (entry in sorted) {
                val baseQty = toBaseQty(entry.matra, entry.unit)
                if (userThresholdBase == null && entry.lowStockThreshold != null) {
                    userThresholdBase = toBaseQty(entry.lowStockThreshold, entry.unit)
                }

                if (entry.tarah == StockType.AAYA) {
                    totalAayaBase = totalAayaBase.add(baseQty)
                    lastAayaBase = baseQty
                    val ratePerBase = entry.rate?.divide(entry.unit.toBaseFactor, 8, MathAndFormat.ROUNDING)
                    lots.addLast(FifoLot(remainingBaseQty = baseQty, ratePerBaseUnit = ratePerBase))
                } else {
                    totalLagaBase = totalLagaBase.add(baseQty)
                    var toConsume = baseQty
                    var entryCost = BigDecimal.ZERO
                    var entryCostUnknown = false

                    while (toConsume.compareTo(BigDecimal.ZERO) > 0 && lots.isNotEmpty()) {
                        val lot = lots.first()
                        val take = minOf(lot.remainingBaseQty, toConsume)
                        lot.remainingBaseQty = lot.remainingBaseQty.subtract(take)
                        toConsume = toConsume.subtract(take)
                        if (lot.ratePerBaseUnit == null) {
                            entryCostUnknown = true
                            hasUnknownLagaCost = true
                        } else {
                            entryCost = entryCost.add(lot.ratePerBaseUnit.multiply(take))
                        }
                        if (lot.remainingBaseQty.compareTo(BigDecimal.ZERO) <= 0) {
                            lots.removeFirst()
                        }
                    }

                    // Shortfall beyond available AAYA lots (only happens if past record edited)
                    if (toConsume.compareTo(BigDecimal.ZERO) > 0) {
                        entryCostUnknown = true
                        hasUnknownLagaCost = true
                    }

                    if (!entryCostUnknown) {
                        lagaValueSum = lagaValueSum.add(entryCost)
                    }
                    consumptions.add(
                        FifoConsumption(
                            lagaEntryId = entry.id,
                            dinak = entry.dinak,
                            farm = entry.farm,
                            naam = entry.naam,
                            consumedBaseQty = baseQty,
                            cost = if (entryCostUnknown) null else MathAndFormat.roundMoney(entryCost),
                        )
                    )
                }
            }

            val bachaBase = totalAayaBase.subtract(totalLagaBase)
            var bachaValueSum = BigDecimal.ZERO
            var hasUnknownBachaCost = false
            for (lot in lots) {
                if (lot.ratePerBaseUnit == null) {
                    hasUnknownBachaCost = true
                } else {
                    bachaValueSum = bachaValueSum.add(lot.ratePerBaseUnit.multiply(lot.remainingBaseQty))
                }
            }

            val isNegative = bachaBase.compareTo(BigDecimal.ZERO) < 0
            val thresholdBase = userThresholdBase ?: lastAayaBase.multiply(LOW_STOCK_RATIO)
            val health = when {
                bachaBase.compareTo(BigDecimal.ZERO) <= 0 -> StockHealth.KHATAM
                thresholdBase.compareTo(BigDecimal.ZERO) > 0 && bachaBase.compareTo(thresholdBase) <= 0 -> StockHealth.KAM
                else -> StockHealth.THEEK
            }

            val displayUnit = when (family) {
                StockUnitFamily.MASS ->
                    if (totalAayaBase >= BigDecimal("1000") || bachaBase.abs() >= BigDecimal("1000")) StockUnit.KG else StockUnit.GRAM
                StockUnitFamily.VOLUME ->
                    if (totalAayaBase >= BigDecimal("1000") || bachaBase.abs() >= BigDecimal("1000")) StockUnit.LTR else StockUnit.ML
                else -> sorted.first().unit
            }

            StockBalance(
                farmKey = farmKey,
                farmDisplay = NameNormalizer.cleanDisplay(sorted.first().farm),
                naamKey = naamKey,
                naamDisplay = NameNormalizer.cleanDisplay(sorted.first().naam),
                unitFamily = family,
                displayUnit = displayUnit,
                aayaQty = fromBaseQty(totalAayaBase, displayUnit),
                lagaQty = fromBaseQty(totalLagaBase, displayUnit),
                bachaQty = fromBaseQty(bachaBase, displayUnit),
                lagaValue = if (hasUnknownLagaCost) null else MathAndFormat.roundMoney(lagaValueSum),
                bachaValue = if (hasUnknownBachaCost || isNegative) null else MathAndFormat.roundMoney(bachaValueSum),
                hasUnknownCost = hasUnknownLagaCost || hasUnknownBachaCost,
                isNegative = isNegative,
                health = health,
                usedLots = consumptions,
                lowStockThresholdBase = userThresholdBase,
            )
        }
    }

    /**
     * Prevents saving a new or edited LAGA entry when quantity exceeds current remaining stock.
     */
    fun validateNewLaga(
        existingEntries: List<StockEntry>,
        candidate: StockEntry,
        excludeEntryId: String? = null,
    ): LagaValidationResult {
        val filtered = if (excludeEntryId.isNullOrBlank()) existingEntries else existingEntries.filter { it.id != excludeEntryId }
        val balance = calculateBalances(filtered).firstOrNull {
            it.farmKey == NameNormalizer.normalizeKey(candidate.farm) &&
                it.naamKey == NameNormalizer.normalizeKey(candidate.naam) &&
                it.unitFamily == candidate.unit.family
        }
        val availableBase = if (balance == null) {
            BigDecimal.ZERO
        } else {
            toBaseQty(balance.bachaQty, balance.displayUnit).coerceAtLeast(BigDecimal.ZERO)
        }
        val requestedBase = toBaseQty(candidate.matra, candidate.unit)
        val displayUnit = balance?.displayUnit ?: candidate.unit
        return LagaValidationResult(
            isAllowed = requestedBase.compareTo(availableBase) <= 0,
            availableBaseQty = availableBase,
            displayUnit = displayUnit,
            availableDisplayQty = fromBaseQty(availableBase, displayUnit),
        )
    }
}
