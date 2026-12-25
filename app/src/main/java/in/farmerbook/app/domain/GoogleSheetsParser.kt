package `in`.farmerbook.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class RawSheetNumberError(
    val tab: String,
    val recordId: String,
    val column: String,
    val rawValue: String,
)

data class ParsedSheetData(
    val biltis: List<Bilti>,
    val storedTotalsByBiltiId: Map<String, BigDecimal>,
    val kharchas: List<KharchaEntry>,
    val stocks: List<StockEntry>,
    val parties: List<String>,
    val farms: List<String>,
    val maals: List<String>,
    val varietiesByMaal: Map<String, List<String>>,
    val bhags: List<String>,
    val settings: Map<String, String>,
    val rawNumberErrors: List<RawSheetNumberError>,
)

/**
 * Pure Kotlin parser reading Google Sheets rows STRICTLY by header name (never column number).
 * Handles reordered columns, Excel serial dates, dd/MM/yyyy dates, blank numeric cells,
 * and corrupt text values (e.g. "abc" in Wajan) without crashing.
 */
object GoogleSheetsParser {

    private val ddMMyyyy = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val serialEpoch = LocalDate.of(1899, 12, 30)

    fun parseAll(
        biltiRows: List<List<Any?>>,
        lineRows: List<List<Any?>>,
        kharchaRows: List<List<Any?>> = emptyList(),
        stockRows: List<List<Any?>> = emptyList(),
        suchiRows: List<List<Any?>> = emptyList(),
        settingsRows: List<List<Any?>> = emptyList(),
    ): ParsedSheetData {
        val errors = mutableListOf<RawSheetNumberError>()

        // 1. Parse Bilti Line first so lines attach cleanly to Biltis
        val linesByBilti = LinkedHashMap<String, MutableList<BiltiLine>>()
        parseByHeader(lineRows).forEach { row ->
            val lineId = row.text("LineID").ifBlank { return@forEach }
            val biltiId = row.text("BiltiID").ifBlank { return@forEach }
            val maal = row.text("Maal")
            val prakar = if (NameNormalizer.isSameName(row.text("Prakar"), "CHHAT")) LineType.CHHAT else LineType.VARIETY
            val rateUnit = if (NameNormalizer.isSameName(row.text("Rate Unit"), "PETI")) RateUnit.PETI else RateUnit.KG
            val haalat = parseStatus(row.text("Haalat"))
            val peti = row.number("Peti", SheetSchema.TAB_BILTI_LINE, lineId, errors)
            val wajan = row.number("Wajan", SheetSchema.TAB_BILTI_LINE, lineId, errors)
            val rate = row.number("Rate", SheetSchema.TAB_BILTI_LINE, lineId, errors)
            val rakam = row.number("Rakam", SheetSchema.TAB_BILTI_LINE, lineId, errors)
            val order = row.number("Kram", SheetSchema.TAB_BILTI_LINE, lineId, errors)?.toInt() ?: 1
            val rev = row.number("Rev", SheetSchema.TAB_BILTI_LINE, lineId, errors)?.toInt() ?: 1

            linesByBilti.getOrPut(biltiId) { mutableListOf() }.add(
                BiltiLine(
                    lineId = lineId,
                    biltiId = biltiId,
                    order = order,
                    maal = maal,
                    prakar = prakar,
                    variety = row.text("Variety"),
                    peti = peti,
                    wajan = wajan,
                    rate = rate,
                    rateUnit = rateUnit,
                    rakam = rakam,
                    rakamManuallyEdited = rakam != null, // "Rakam hi sach hai"
                    haalat = haalat,
                    rev = rev,
                )
            )
        }

        // 2. Parse Bilti headers
        val storedTotals = mutableMapOf<String, BigDecimal>()
        val biltis = mutableListOf<Bilti>()
        parseByHeader(biltiRows).forEach { row ->
            val id = row.text("BiltiID").ifBlank { return@forEach }
            val date = parseDate(row.raw("Dinak")) ?: LocalDate.now()
            val storedKul = row.number("Kul Rakam", SheetSchema.TAB_BILTI, id, errors)
            if (storedKul != null) storedTotals[id] = storedKul

            biltis += Bilti(
                biltiId = id,
                dinak = date,
                party = row.text("Party"),
                farm = row.text("Farm"),
                grahak = row.text("Grahak"),
                biltiNo = row.text("Bilti No"),
                photoLink = row.text("Photo Link"),
                parapat = row.number("Parapat", SheetSchema.TAB_BILTI, id, errors),
                note = row.text("Note"),
                haalat = parseStatus(row.text("Haalat")),
                rev = row.number("Rev", SheetSchema.TAB_BILTI, id, errors)?.toInt() ?: 1,
                updatedAtIso = row.text("Badla Kab"),
                lines = linesByBilti[id].orEmpty().sortedBy { it.order },
            )
        }

        // 3. Parse Kharcha
        val kharchas = mutableListOf<KharchaEntry>()
        parseByHeader(kharchaRows).forEach { row ->
            val id = row.text("ID").ifBlank { return@forEach }
            val rakam = row.number("Rakam", SheetSchema.TAB_KHARCHA, id, errors) ?: BigDecimal.ZERO
            kharchas += KharchaEntry(
                id = id,
                dinak = parseDate(row.raw("Dinak")) ?: LocalDate.now(),
                farm = row.text("Farm"),
                tarah = if (NameNormalizer.isSameName(row.text("Tarah"), "PARAPTI")) KharchaType.PARAPTI else KharchaType.KHARCHA,
                bhag = row.text("Bhag"),
                vivaran = row.text("Vivaran"),
                rakam = rakam,
                billLink = row.text("Bill Link"),
                haalat = parseStatus(row.text("Haalat")),
                rev = row.number("Rev", SheetSchema.TAB_KHARCHA, id, errors)?.toInt() ?: 1,
                updatedAtIso = row.text("Badla Kab"),
            )
        }

        // 4. Parse Stock
        val stocks = mutableListOf<StockEntry>()
        parseByHeader(stockRows).forEach { row ->
            val id = row.text("ID").ifBlank { return@forEach }
            val matra = row.number("Matra", SheetSchema.TAB_STOCK, id, errors) ?: BigDecimal.ZERO
            val unit = StockUnit.fromCode(row.text("Unit")) ?: StockUnit.KG
            stocks += StockEntry(
                id = id,
                dinak = parseDate(row.raw("Dinak")) ?: LocalDate.now(),
                farm = row.text("Farm"),
                naam = row.text("Naam"),
                tarah = if (NameNormalizer.isSameName(row.text("Tarah"), "LAGA")) StockType.LAGA else StockType.AAYA,
                matra = matra,
                unit = unit,
                rate = row.number("Rate", SheetSchema.TAB_STOCK, id, errors), // blank stays null ("pata nahi")
                vivaran = row.text("Vivaran"),
                haalat = parseStatus(row.text("Haalat")),
                rev = row.number("Rev", SheetSchema.TAB_STOCK, id, errors)?.toInt() ?: 1,
                updatedAtIso = row.text("Badla Kab"),
            )
        }

        // 5. Parse Suchi
        val parties = mutableListOf<String>()
        val farms = mutableListOf<String>()
        val maals = mutableListOf<String>()
        val varieties = LinkedHashMap<String, MutableList<String>>()
        val bhags = mutableListOf<String>()
        parseByHeader(suchiRows).forEach { row ->
            val tarah = NameNormalizer.normalizeKey(row.text("Tarah"))
            val naam = NameNormalizer.cleanDisplay(row.text("Naam"))
            if (naam.isEmpty()) return@forEach
            val active = !NameNormalizer.isSameName(row.text("Chalu"), "NAHI")
            if (!active) return@forEach
            when (tarah) {
                "party" -> parties += naam
                "farm" -> farms += naam
                "maal" -> maals += naam
                "bhag" -> bhags += naam
                "variety" -> {
                    val maalKey = NameNormalizer.normalizeKey(row.text("Kis Maal Ki"))
                    if (maalKey.isNotEmpty()) varieties.getOrPut(maalKey) { mutableListOf() }.add(naam)
                }
            }
        }

        // 6. Parse Settings
        val settings = LinkedHashMap<String, String>()
        parseByHeader(settingsRows).forEach { row ->
            val key = row.text("Naam")
            if (key.isNotEmpty()) settings[key] = row.text("Value")
        }

        return ParsedSheetData(
            biltis = biltis.sortedWith(compareByDescending<Bilti> { it.dinak }.thenByDescending { it.biltiNo }),
            storedTotalsByBiltiId = storedTotals,
            kharchas = kharchas,
            stocks = stocks,
            parties = parties.distinctBy { NameNormalizer.normalizeKey(it) },
            farms = farms.distinctBy { NameNormalizer.normalizeKey(it) },
            maals = maals.ifEmpty { DefaultMasterLists.initialMaal }.distinctBy { NameNormalizer.normalizeKey(it) },
            varietiesByMaal = varieties,
            bhags = bhags.ifEmpty { DefaultMasterLists.initialKharchaBhag }.distinctBy { NameNormalizer.normalizeKey(it) },
            settings = settings,
            rawNumberErrors = errors,
        )
    }

    fun parseDate(raw: Any?): LocalDate? {
        if (raw == null) return null
        if (raw is Number) {
            return runCatching { serialEpoch.plusDays(raw.toLong()) }.getOrNull()
        }
        val text = raw.toString().trim()
        if (text.isEmpty()) return null
        text.toDoubleOrNull()?.let { serial ->
            return runCatching { serialEpoch.plusDays(serial.toLong()) }.getOrNull()
        }
        return runCatching { LocalDate.parse(text, ddMMyyyy) }.getOrNull()
            ?: runCatching { LocalDate.parse(text) }.getOrNull()
    }

    private fun parseStatus(raw: String): RecordStatus =
        if (NameNormalizer.isSameName(raw, "KACHRA")) RecordStatus.KACHRA else RecordStatus.CHALU

    private class HeaderRow(
        private val indexByKey: Map<String, Int>,
        private val cells: List<Any?>,
    ) {
        fun raw(header: String): Any? {
            val idx = indexByKey[NameNormalizer.normalizeKey(header)] ?: return null
            return cells.getOrNull(idx)
        }

        fun text(header: String): String = raw(header)?.toString()?.trim().orEmpty()

        fun number(
            header: String,
            tab: String,
            recordId: String,
            errors: MutableList<RawSheetNumberError>,
        ): BigDecimal? {
            val value = raw(header) ?: return null
            if (value is Number) {
                return BigDecimal.valueOf(value.toDouble()).stripTrailingZeros()
                    .let { if (it.scale() < 0) it.setScale(0) else it }
            }
            val s = value.toString().replace(",", "").trim()
            if (s.isEmpty()) return null
            return s.toBigDecimalOrNull() ?: run {
                errors += RawSheetNumberError(tab, recordId, header, value.toString())
                null
            }
        }
    }

    private fun parseByHeader(rows: List<List<Any?>>): List<HeaderRow> {
        if (rows.size < 2) return emptyList()
        val headers = rows.first()
        val indexByKey = mutableMapOf<String, Int>()
        headers.forEachIndexed { idx, cell ->
            val key = NameNormalizer.normalizeKey(cell?.toString().orEmpty())
            if (key.isNotEmpty()) indexByKey[key] = idx
        }
        return rows.drop(1).map { HeaderRow(indexByKey, it) }
    }
}
