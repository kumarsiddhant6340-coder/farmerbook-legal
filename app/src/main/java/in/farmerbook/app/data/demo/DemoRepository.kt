package `in`.farmerbook.app.data.demo

import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiCalculator
import `in`.farmerbook.app.domain.DefaultMasterLists
import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.StockEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Isolated in-memory repository for Demo Mode.
 * Supports full Create, Edit, Trash (Kachra), Restore, quick amount fill,
 * Kharcha, Stock (FIFO), custom low-stock limits, and master lists.
 * NEVER communicates with Room, WorkManager, or Google Sheets.
 */
class DemoRepository(private val todayProvider: () -> LocalDate = { LocalDate.now() }) {

    private val _biltis = MutableStateFlow(DemoSeedData.generateBiltis(todayProvider()))
    val biltis: StateFlow<List<Bilti>> = _biltis.asStateFlow()

    private val _kharchas = MutableStateFlow(DemoSeedData.generateKharchas(todayProvider()))
    val kharchas: StateFlow<List<KharchaEntry>> = _kharchas.asStateFlow()

    private val _stocks = MutableStateFlow(DemoSeedData.generateStocks(todayProvider()))
    val stocks: StateFlow<List<StockEntry>> = _stocks.asStateFlow()

    private val _thresholds = MutableStateFlow<Map<String, BigDecimal>>(emptyMap())
    val thresholds: StateFlow<Map<String, BigDecimal>> = _thresholds.asStateFlow()

    private val _parties = MutableStateFlow(DemoSeedData.initialParties())
    val parties: StateFlow<List<String>> = _parties.asStateFlow()

    private val _farms = MutableStateFlow(DemoSeedData.initialFarms())
    val farms: StateFlow<List<String>> = _farms.asStateFlow()

    private val _maals = MutableStateFlow(DefaultMasterLists.initialMaal)
    val maals: StateFlow<List<String>> = _maals.asStateFlow()

    private val _bhags = MutableStateFlow(DefaultMasterLists.initialKharchaBhag)
    val bhags: StateFlow<List<String>> = _bhags.asStateFlow()

    private val _varietiesByMaal = MutableStateFlow(
        mapOf("baigan" to DefaultMasterLists.initialBaiganVarieties)
    )
    val varietiesByMaal: StateFlow<Map<String, List<String>>> = _varietiesByMaal.asStateFlow()

    fun addParty(name: String) {
        val clean = NameNormalizer.cleanDisplay(name)
        if (clean.isEmpty()) return
        if (_parties.value.none { NameNormalizer.isSameName(it, clean) }) {
            _parties.value = (_parties.value + clean).sorted()
        }
    }

    fun addFarm(name: String) {
        val clean = NameNormalizer.cleanDisplay(name)
        if (clean.isEmpty()) return
        if (_farms.value.none { NameNormalizer.isSameName(it, clean) }) {
            _farms.value = (_farms.value + clean).sorted()
        }
    }

    fun addMaal(name: String) {
        val clean = NameNormalizer.cleanDisplay(name)
        if (clean.isEmpty()) return
        if (_maals.value.none { NameNormalizer.isSameName(it, clean) }) {
            _maals.value = _maals.value + clean
        }
    }

    fun addBhag(name: String) {
        val clean = NameNormalizer.cleanDisplay(name)
        if (clean.isEmpty()) return
        if (_bhags.value.none { NameNormalizer.isSameName(it, clean) }) {
            _bhags.value = _bhags.value + clean
        }
    }

    fun addVariety(maal: String, variety: String) {
        val maalKey = NameNormalizer.normalizeKey(maal)
        val clean = NameNormalizer.cleanDisplay(variety)
        if (maalKey.isEmpty() || clean.isEmpty()) return
        val current = _varietiesByMaal.value[maalKey].orEmpty()
        if (current.none { NameNormalizer.isSameName(it, clean) }) {
            _varietiesByMaal.value = _varietiesByMaal.value + (maalKey to (current + clean))
        }
    }

    fun upsertBilti(bilti: Bilti) {
        addParty(bilti.party)
        addFarm(bilti.farm)
        for (line in bilti.lines) {
            addMaal(line.maal)
            if (line.variety.isNotBlank()) addVariety(line.maal, line.variety)
        }
        val current = _biltis.value.toMutableList()
        val idx = current.indexOfFirst { it.biltiId == bilti.biltiId }
        val updated = if (idx >= 0) {
            val prev = current[idx]
            bilti.copy(rev = prev.rev + 1, updatedAtIso = todayProvider().toString())
        } else {
            bilti.copy(updatedAtIso = todayProvider().toString())
        }
        if (idx >= 0) current[idx] = updated else current.add(updated)
        _biltis.value = current.sortedWith(compareByDescending<Bilti> { it.dinak }.thenByDescending { it.biltiNo })
    }

    fun moveToTrash(biltiId: String) {
        val todayIso = todayProvider().toString()
        _biltis.value = _biltis.value.map {
            if (it.biltiId == biltiId) {
                it.copy(haalat = RecordStatus.KACHRA, rev = it.rev + 1, updatedAtIso = todayIso)
            } else it
        }
    }

    fun restoreFromTrash(biltiId: String) {
        val todayIso = todayProvider().toString()
        _biltis.value = _biltis.value.map {
            if (it.biltiId == biltiId) {
                it.copy(haalat = RecordStatus.CHALU, rev = it.rev + 1, updatedAtIso = todayIso)
            } else it
        }
    }

    fun updateLineAmounts(biltiId: String, updatedAmounts: Map<String, Pair<BigDecimal?, BigDecimal?>>) {
        val todayIso = todayProvider().toString()
        _biltis.value = _biltis.value.map { b ->
            if (b.biltiId != biltiId) b
            else {
                val newLines = b.lines.map { line ->
                    val pair = updatedAmounts[line.lineId] ?: return@map line
                    val (newRate, newRakam) = pair
                    val resolvedRate = newRate ?: BiltiCalculator.calculateRateFromRakam(
                        peti = line.peti,
                        wajan = line.wajan,
                        rakam = newRakam,
                        rateUnit = line.rateUnit,
                    )
                    line.copy(
                        rate = resolvedRate,
                        rakam = newRakam,
                        rakamManuallyEdited = true,
                        rev = line.rev + 1,
                    )
                }
                b.copy(lines = newLines, rev = b.rev + 1, updatedAtIso = todayIso)
            }
        }
    }

    // ===== Phase 5: Demo Kharcha =====

    fun upsertKharcha(entry: KharchaEntry) {
        if (entry.isFromStock) return
        addFarm(entry.farm)
        addBhag(entry.bhag)
        val current = _kharchas.value.toMutableList()
        val idx = current.indexOfFirst { it.id == entry.id }
        val updated = if (idx >= 0) {
            entry.copy(rev = current[idx].rev + 1, updatedAtIso = todayProvider().toString(), isFromStock = false)
        } else {
            entry.copy(updatedAtIso = todayProvider().toString(), isFromStock = false)
        }
        if (idx >= 0) current[idx] = updated else current.add(updated)
        _kharchas.value = current.sortedByDescending { it.dinak }
    }

    fun moveKharchaToTrash(id: String) {
        val todayIso = todayProvider().toString()
        _kharchas.value = _kharchas.value.map {
            if (it.id == id && !it.isFromStock) it.copy(haalat = RecordStatus.KACHRA, rev = it.rev + 1, updatedAtIso = todayIso) else it
        }
    }

    fun restoreKharchaFromTrash(id: String) {
        val todayIso = todayProvider().toString()
        _kharchas.value = _kharchas.value.map {
            if (it.id == id && !it.isFromStock) it.copy(haalat = RecordStatus.CHALU, rev = it.rev + 1, updatedAtIso = todayIso) else it
        }
    }

    // ===== Phase 5: Demo Stock =====

    fun upsertStock(entry: StockEntry) {
        addFarm(entry.farm)
        val current = _stocks.value.toMutableList()
        val idx = current.indexOfFirst { it.id == entry.id }
        val updated = if (idx >= 0) {
            entry.copy(rev = current[idx].rev + 1, updatedAtIso = todayProvider().toString())
        } else {
            entry.copy(updatedAtIso = todayProvider().toString())
        }
        if (idx >= 0) current[idx] = updated else current.add(updated)
        _stocks.value = current.sortedByDescending { it.dinak }
    }

    fun moveStockToTrash(id: String) {
        val todayIso = todayProvider().toString()
        _stocks.value = _stocks.value.map {
            if (it.id == id) it.copy(haalat = RecordStatus.KACHRA, rev = it.rev + 1, updatedAtIso = todayIso) else it
        }
    }

    fun restoreStockFromTrash(id: String) {
        val todayIso = todayProvider().toString()
        _stocks.value = _stocks.value.map {
            if (it.id == id) it.copy(haalat = RecordStatus.CHALU, rev = it.rev + 1, updatedAtIso = todayIso) else it
        }
    }

    fun setStockThreshold(groupKey: String, thresholdBaseQty: BigDecimal) {
        _thresholds.value = _thresholds.value + (groupKey to thresholdBaseQty)
    }

    fun resetDemo() {
        _parties.value = DemoSeedData.initialParties()
        _farms.value = DemoSeedData.initialFarms()
        _maals.value = DefaultMasterLists.initialMaal
        _bhags.value = DefaultMasterLists.initialKharchaBhag
        _varietiesByMaal.value = mapOf("baigan" to DefaultMasterLists.initialBaiganVarieties)
        _thresholds.value = emptyMap()
        _biltis.value = DemoSeedData.generateBiltis(todayProvider())
        _kharchas.value = DemoSeedData.generateKharchas(todayProvider())
        _stocks.value = DemoSeedData.generateStocks(todayProvider())
    }
}
