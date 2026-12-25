package `in`.farmerbook.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

sealed class SheetCellValue {
    data object Empty : SheetCellValue()
    data class Text(val value: String) : SheetCellValue()
    data class Num(val value: BigDecimal) : SheetCellValue()
}

data class SheetRowSnapshot(
    val rowIndex0Based: Int,
    val id: String,
    val rev: Int,
    val valuesByHeaderKey: Map<String, String>,
)

data class SheetTabState(
    val sheetId: Int,
    val headers: List<String>,
    val rowsById: Map<String, SheetRowSnapshot>,
) {
    fun headerIndex(headerName: String): Int {
        val target = NameNormalizer.normalizeKey(headerName)
        return headers.indexOfFirst { NameNormalizer.normalizeKey(it) == target }
    }
}

/**
 * Pure Kotlin writer producing Google Sheets API v4 atomic batchUpdate JSON payloads.
 * - ALL text cells (including "=1+1", "+50", dates, notes, names, IDs) use literal `stringValue`.
 * - Blank numeric values (rate, rakam, parapat, peti, wajan) emit EMPTY cell `{}`, NEVER `0`.
 * - Dinak is strictly formatted `dd/MM/yyyy` without any time component.
 * - Rows are ALWAYS located by ID column lookup, never hardcoded row numbers.
 * - KACHRA NEVER deletes rows — only updates `Haalat`, `Rev`, and `Badla Kab`.
 */
object SheetRowWriter {

    private val ddMMyyyy: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun detectConflict(remoteRev: Int, baseRev: Int): Boolean = remoteRev != baseRev

    fun biltiCellMap(bilti: Bilti, rev: Int, updatedAtIso: String): Map<String, SheetCellValue> {
        val summary = BiltiCalculator.summarizeBilti(bilti)
        val hasAnyAmount = bilti.lines.any { it.haalat == RecordStatus.CHALU && it.rakam != null }
        val kulRakamCell = if (hasAnyAmount) SheetCellValue.Num(summary.totalRakam) else SheetCellValue.Empty

        return linkedMapOf(
            "BiltiID" to SheetCellValue.Text(bilti.biltiId),
            "Dinak" to formatDateCell(bilti.dinak),
            "Party" to SheetCellValue.Text(bilti.party),
            "Farm" to SheetCellValue.Text(bilti.farm),
            "Grahak" to SheetCellValue.Text(bilti.grahak),
            "Bilti No" to SheetCellValue.Text(bilti.biltiNo),
            "Photo Link" to SheetCellValue.Text(bilti.photoLink),
            "Kul Peti" to SheetCellValue.Num(summary.totalPeti),
            "Kul Wajan" to SheetCellValue.Num(summary.totalWajan),
            "Kul Rakam" to kulRakamCell,
            "Parapat" to nullableNumCell(bilti.parapat),
            "Note" to SheetCellValue.Text(bilti.note),
            "Haalat" to SheetCellValue.Text(bilti.haalat.name),
            "Rev" to SheetCellValue.Num(BigDecimal.valueOf(rev.toLong())),
            "Badla Kab" to SheetCellValue.Text(updatedAtIso),
        )
    }

    fun lineCellMap(line: BiltiLine, biltiId: String, rev: Int): Map<String, SheetCellValue> = linkedMapOf(
        "LineID" to SheetCellValue.Text(line.lineId),
        "BiltiID" to SheetCellValue.Text(biltiId),
        "Kram" to SheetCellValue.Num(BigDecimal.valueOf(line.order.toLong())),
        "Maal" to SheetCellValue.Text(line.maal),
        "Prakar" to SheetCellValue.Text(line.prakar.name),
        "Variety" to SheetCellValue.Text(line.variety),
        "Peti" to nullableNumCell(line.peti),
        "Wajan" to nullableNumCell(line.wajan),
        "Rate" to nullableNumCell(line.rate),
        "Rate Unit" to SheetCellValue.Text(line.rateUnit.name),
        "Rakam" to nullableNumCell(line.rakam),
        "Haalat" to SheetCellValue.Text(line.haalat.name),
        "Rev" to SheetCellValue.Num(BigDecimal.valueOf(rev.toLong())),
    )

    fun badlavLogCellMap(
        samayIso: String,
        kahan: String,
        id: String,
        kya: String,
        purana: String,
        naya: String,
    ): Map<String, SheetCellValue> = linkedMapOf(
        "Samay" to SheetCellValue.Text(samayIso),
        "Kahan" to SheetCellValue.Text(kahan),
        "ID" to SheetCellValue.Text(id),
        "Kya" to SheetCellValue.Text(kya),
        "Purana" to SheetCellValue.Text(purana),
        "Naya" to SheetCellValue.Text(naya),
    )

    fun suchiCellMap(
        tarah: String,
        naam: String,
        parentMaal: String,
        order: Int,
    ): Map<String, SheetCellValue> = linkedMapOf(
        "Tarah" to SheetCellValue.Text(tarah.uppercase()),
        "Naam" to SheetCellValue.Text(naam),
        "Kis Maal Ki" to SheetCellValue.Text(parentMaal),
        "Mobile" to SheetCellValue.Text(""),
        "Chalu" to SheetCellValue.Text("HAAN"),
        "Kram" to SheetCellValue.Num(BigDecimal.valueOf(order.toLong())),
    )

    /**
     * Builds ONE atomic batchUpdate JSON containing:
     * - Bilti header row (update by ID if already present, else append)
     * - ALL Bilti Line rows (update by ID if already present, else append)
     * - Optional Badlav Log row (for edits / trash / restore / fill amount)
     * - Optional new Suchi rows (deduplicated against existing)
     * Returns null if nothing needs to be written (e.g., idempotent retry where ID already exists on CREATE).
     */
    fun buildAtomicBiltiBatchUpdateJson(
        bilti: Bilti,
        targetRev: Int,
        isCreate: Boolean,
        operationLabel: String,
        oldSummaryText: String,
        newSummaryText: String,
        newSuchiItems: List<Triple<String, String, String>>,
        biltiTab: SheetTabState,
        lineTab: SheetTabState,
        badlavTab: SheetTabState?,
        suchiTab: SheetTabState?,
        existingSuchiKeys: Set<String>,
        nowIso: String = Instant.now().toString(),
    ): String? {
        val requests = mutableListOf<String>()

        // 1. Bilti header row — locate strictly by BiltiID
        val existingBiltiRow = biltiTab.rowsById[bilti.biltiId]
        val biltiValues = mapToRowValues(biltiTab.headers, biltiCellMap(bilti, targetRev, nowIso))

        if (isCreate && existingBiltiRow != null) {
            // Idempotent retry: Bilti already made it to the Sheet before timeout!
            // Only append any lines that didn't make it (atomic remainder).
            val missingLines = bilti.lines.filter { it.lineId !in lineTab.rowsById }
            if (missingLines.isEmpty()) return null
            val missingRows = missingLines.map { line ->
                mapToRowValues(lineTab.headers, lineCellMap(line, bilti.biltiId, targetRev))
            }
            requests += buildAppendCellsRequest(lineTab.sheetId, missingRows)
            return wrapRequests(requests)
        }

        if (existingBiltiRow != null) {
            requests += buildUpdateRowRequest(biltiTab.sheetId, existingBiltiRow.rowIndex0Based, biltiValues)
        } else {
            requests += buildAppendCellsRequest(biltiTab.sheetId, listOf(biltiValues))
        }

        // 2. Bilti Line rows — update existing by LineID, append new ones
        val linesToAppend = mutableListOf<List<SheetCellValue>>()
        bilti.lines.forEach { line ->
            val lineValues = mapToRowValues(lineTab.headers, lineCellMap(line, bilti.biltiId, targetRev))
            val existingLine = lineTab.rowsById[line.lineId]
            if (existingLine != null) {
                requests += buildUpdateRowRequest(lineTab.sheetId, existingLine.rowIndex0Based, lineValues)
            } else {
                linesToAppend += lineValues
            }
        }
        if (linesToAppend.isNotEmpty()) {
            requests += buildAppendCellsRequest(lineTab.sheetId, linesToAppend)
        }

        // 3. Badlav Log row on edits / status changes (keeps audit trail)
        if (!isCreate && badlavTab != null) {
            val logValues = mapToRowValues(
                badlavTab.headers,
                badlavLogCellMap(
                    samayIso = nowIso,
                    kahan = "Bilti",
                    id = bilti.biltiId,
                    kya = operationLabel,
                    purana = oldSummaryText,
                    naya = newSummaryText,
                ),
            )
            requests += buildAppendCellsRequest(badlavTab.sheetId, listOf(logValues))
        }

        // 4. New Suchi master items (only unseen normalized keys)
        if (suchiTab != null && newSuchiItems.isNotEmpty()) {
            val seen = existingSuchiKeys.toMutableSet()
            val suchiRows = mutableListOf<List<SheetCellValue>>()
            var nextOrder = existingSuchiKeys.size + 1
            newSuchiItems.forEach { (tarah, naam, parentMaal) ->
                val cleanNaam = NameNormalizer.cleanDisplay(naam)
                if (cleanNaam.isBlank()) return@forEach
                val key = "${tarah.uppercase()}|${NameNormalizer.normalizeKey(cleanNaam)}"
                if (seen.add(key)) {
                    suchiRows += mapToRowValues(
                        suchiTab.headers,
                        suchiCellMap(tarah, cleanNaam, parentMaal, nextOrder++),
                    )
                }
            }
            if (suchiRows.isNotEmpty()) {
                requests += buildAppendCellsRequest(suchiTab.sheetId, suchiRows)
            }
        }

        return if (requests.isEmpty()) null else wrapRequests(requests)
    }

    /**
     * Updates ONLY the Photo Link cell of the row matched by BiltiID (strictly as stringValue).
     */
    fun buildPhotoLinkUpdateJson(
        biltiTab: SheetTabState,
        biltiId: String,
        photoUrl: String,
    ): String? {
        val row = biltiTab.rowsById[biltiId] ?: return null
        val col = biltiTab.headerIndex("Photo Link")
        if (col < 0) return null
        val req = buildUpdateSingleCellRequest(
            sheetId = biltiTab.sheetId,
            rowIndex0Based = row.rowIndex0Based,
            colIndex0Based = col,
            value = SheetCellValue.Text(photoUrl),
        )
        return wrapRequests(listOf(req))
    }

    fun formatDateCell(date: LocalDate): SheetCellValue.Text =
        SheetCellValue.Text(date.format(ddMMyyyy))

    fun nullableNumCell(value: BigDecimal?): SheetCellValue =
        if (value == null) SheetCellValue.Empty else SheetCellValue.Num(value)

    fun summarizeBiltiForLog(bilti: Bilti): String {
        val s = BiltiCalculator.summarizeBilti(bilti)
        val dateStr = bilti.dinak.format(ddMMyyyy)
        val notePart = bilti.note.trim().takeIf { it.isNotEmpty() }?.let { " | Note $it" }.orEmpty()
        return "$dateStr | ${bilti.party} | ${bilti.farm} | ${s.totalPeti.toPlainString()}p | ${s.totalWajan.toPlainString()}kg | Rs ${s.totalRakam.toPlainString()} | Parapat ${bilti.parapat?.toPlainString() ?: "-"}$notePart | ${bilti.haalat.name}"
    }

    // ===== Phase 5: Kharcha & Stock Writers =====

    fun kharchaCellMap(entry: KharchaEntry, rev: Int, updatedAtIso: String): Map<String, SheetCellValue> = linkedMapOf(
        "ID" to SheetCellValue.Text(entry.id),
        "Dinak" to formatDateCell(entry.dinak),
        "Farm" to SheetCellValue.Text(entry.farm),
        "Tarah" to SheetCellValue.Text(entry.tarah.name),
        "Bhag" to SheetCellValue.Text(entry.bhag),
        "Vivaran" to SheetCellValue.Text(entry.vivaran),
        "Rakam" to SheetCellValue.Num(entry.rakam),
        "Bill Link" to SheetCellValue.Text(entry.billLink),
        "Haalat" to SheetCellValue.Text(entry.haalat.name),
        "Rev" to SheetCellValue.Num(BigDecimal.valueOf(rev.toLong())),
        "Badla Kab" to SheetCellValue.Text(updatedAtIso),
    )

    fun stockCellMap(entry: StockEntry, rev: Int, updatedAtIso: String): Map<String, SheetCellValue> = linkedMapOf(
        "ID" to SheetCellValue.Text(entry.id),
        "Dinak" to formatDateCell(entry.dinak),
        "Farm" to SheetCellValue.Text(entry.farm),
        "Naam" to SheetCellValue.Text(entry.naam),
        "Tarah" to SheetCellValue.Text(entry.tarah.name),
        "Matra" to SheetCellValue.Num(entry.matra),
        "Unit" to SheetCellValue.Text(entry.unit.code),
        "Rate" to nullableNumCell(entry.rate), // blank stays empty {}, NEVER 0 ("pata nahi")
        "Vivaran" to SheetCellValue.Text(entry.vivaran),
        "Haalat" to SheetCellValue.Text(entry.haalat.name),
        "Rev" to SheetCellValue.Num(BigDecimal.valueOf(rev.toLong())),
        "Badla Kab" to SheetCellValue.Text(updatedAtIso),
    )

    fun buildAtomicKharchaBatchUpdateJson(
        entry: KharchaEntry,
        targetRev: Int,
        isCreate: Boolean,
        operationLabel: String,
        oldSummaryText: String,
        newSummaryText: String,
        newSuchiItems: List<Triple<String, String, String>>,
        kharchaTab: SheetTabState,
        badlavTab: SheetTabState?,
        suchiTab: SheetTabState?,
        existingSuchiKeys: Set<String>,
        nowIso: String = Instant.now().toString(),
    ): String? {
        // STRICT RULE: Virtual "[stock se]" entries must NEVER be written to the Sheet Kharcha tab!
        if (entry.isFromStock) return null
        val requests = mutableListOf<String>()
        val existingRow = kharchaTab.rowsById[entry.id]
        if (isCreate && existingRow != null) return null // Idempotent retry — zero duplicates

        val rowValues = mapToRowValues(kharchaTab.headers, kharchaCellMap(entry, targetRev, nowIso))
        requests += if (existingRow != null) {
            buildUpdateRowRequest(kharchaTab.sheetId, existingRow.rowIndex0Based, rowValues)
        } else {
            buildAppendCellsRequest(kharchaTab.sheetId, listOf(rowValues))
        }

        if (!isCreate && badlavTab != null) {
            val logValues = mapToRowValues(
                badlavTab.headers,
                badlavLogCellMap(nowIso, "Kharcha", entry.id, operationLabel, oldSummaryText, newSummaryText),
            )
            requests += buildAppendCellsRequest(badlavTab.sheetId, listOf(logValues))
        }

        appendNewSuchiIfAny(requests, suchiTab, newSuchiItems, existingSuchiKeys)
        return if (requests.isEmpty()) null else wrapRequests(requests)
    }

    fun buildAtomicStockBatchUpdateJson(
        entry: StockEntry,
        targetRev: Int,
        isCreate: Boolean,
        operationLabel: String,
        oldSummaryText: String,
        newSummaryText: String,
        newSuchiItems: List<Triple<String, String, String>>,
        stockTab: SheetTabState,
        badlavTab: SheetTabState?,
        suchiTab: SheetTabState?,
        existingSuchiKeys: Set<String>,
        nowIso: String = Instant.now().toString(),
    ): String? {
        val requests = mutableListOf<String>()
        val existingRow = stockTab.rowsById[entry.id]
        if (isCreate && existingRow != null) return null // Idempotent retry — zero duplicates

        val rowValues = mapToRowValues(stockTab.headers, stockCellMap(entry, targetRev, nowIso))
        requests += if (existingRow != null) {
            buildUpdateRowRequest(stockTab.sheetId, existingRow.rowIndex0Based, rowValues)
        } else {
            buildAppendCellsRequest(stockTab.sheetId, listOf(rowValues))
        }

        if (!isCreate && badlavTab != null) {
            val logValues = mapToRowValues(
                badlavTab.headers,
                badlavLogCellMap(nowIso, "Stock", entry.id, operationLabel, oldSummaryText, newSummaryText),
            )
            requests += buildAppendCellsRequest(badlavTab.sheetId, listOf(logValues))
        }

        appendNewSuchiIfAny(requests, suchiTab, newSuchiItems, existingSuchiKeys)
        return if (requests.isEmpty()) null else wrapRequests(requests)
    }

    fun buildBillLinkUpdateJson(
        kharchaTab: SheetTabState,
        kharchaId: String,
        billUrl: String,
    ): String? {
        val row = kharchaTab.rowsById[kharchaId] ?: return null
        val col = kharchaTab.headerIndex("Bill Link")
        if (col < 0) return null
        return wrapRequests(listOf(buildUpdateSingleCellRequest(kharchaTab.sheetId, row.rowIndex0Based, col, SheetCellValue.Text(billUrl))))
    }

    fun summarizeKharchaForLog(entry: KharchaEntry): String =
        "${entry.dinak.format(ddMMyyyy)} | ${entry.tarah.name} | ${entry.farm} | ${entry.bhag} | Rs ${entry.rakam.toPlainString()} | ${entry.vivaran} | ${entry.haalat.name}"

    fun summarizeStockForLog(entry: StockEntry): String =
        "${entry.dinak.format(ddMMyyyy)} | ${entry.tarah.name} | ${entry.farm} | ${entry.naam} | ${entry.matra.toPlainString()} ${entry.unit.code} | Rate ${entry.rate?.toPlainString() ?: "pata nahi"} | ${entry.haalat.name}"

    private fun appendNewSuchiIfAny(
        requests: MutableList<String>,
        suchiTab: SheetTabState?,
        newSuchiItems: List<Triple<String, String, String>>,
        existingSuchiKeys: Set<String>,
    ) {
        if (suchiTab == null || newSuchiItems.isEmpty()) return
        val seen = existingSuchiKeys.toMutableSet()
        val suchiRows = mutableListOf<List<SheetCellValue>>()
        var nextOrder = existingSuchiKeys.size + 1
        newSuchiItems.forEach { (tarah, naam, parentMaal) ->
            val cleanNaam = NameNormalizer.cleanDisplay(naam)
            if (cleanNaam.isBlank()) return@forEach
            val key = "${tarah.uppercase()}|${NameNormalizer.normalizeKey(cleanNaam)}"
            if (seen.add(key)) {
                suchiRows += mapToRowValues(suchiTab.headers, suchiCellMap(tarah, cleanNaam, parentMaal, nextOrder++))
            }
        }
        if (suchiRows.isNotEmpty()) {
            requests += buildAppendCellsRequest(suchiTab.sheetId, suchiRows)
        }
    }

    fun parseTabState(
        sheetId: Int,
        rows: List<List<Any?>>,
        idHeader: String,
    ): SheetTabState {
        if (rows.isEmpty()) return SheetTabState(sheetId, emptyList(), emptyMap())
        val headers = rows.first().map { it?.toString()?.trim().orEmpty() }
        val idCol = headers.indexOfFirst { NameNormalizer.isSameName(it, idHeader) }
        val revCol = headers.indexOfFirst { NameNormalizer.isSameName(it, "Rev") }
        val map = LinkedHashMap<String, SheetRowSnapshot>()
        if (idCol >= 0) {
            for (r in 1 until rows.size) {
                val row = rows[r]
                val id = row.getOrNull(idCol)?.toString()?.trim().orEmpty()
                if (id.isEmpty()) continue
                val revRaw = if (revCol >= 0) row.getOrNull(revCol)?.toString()?.trim().orEmpty() else ""
                val rev = revRaw.toDoubleOrNull()?.toInt() ?: 1
                val valuesByHeader = LinkedHashMap<String, String>()
                headers.forEachIndexed { c, h ->
                    val hk = NameNormalizer.normalizeKey(h)
                    if (hk.isNotEmpty()) valuesByHeader[hk] = row.getOrNull(c)?.toString()?.trim().orEmpty()
                }
                map[id] = SheetRowSnapshot(
                    rowIndex0Based = r,
                    id = id,
                    rev = rev,
                    valuesByHeaderKey = valuesByHeader,
                )
            }
        }
        return SheetTabState(sheetId, headers, map)
    }

    private fun mapToRowValues(
        headers: List<String>,
        valuesByHeader: Map<String, SheetCellValue>,
    ): List<SheetCellValue> {
        val normMap = valuesByHeader.entries.associate { (k, v) -> NameNormalizer.normalizeKey(k) to v }
        return headers.map { header ->
            normMap[NameNormalizer.normalizeKey(header)] ?: SheetCellValue.Empty
        }
    }

    private fun buildAppendCellsRequest(sheetId: Int, rows: List<List<SheetCellValue>>): String {
        val rowsJson = rows.joinToString(",") { row -> """{"values":[${row.joinToString(",") { cellJson(it) }}]}""" }
        return """{"appendCells":{"sheetId":$sheetId,"fields":"userEnteredValue","rows":[$rowsJson]}}"""
    }

    private fun buildUpdateRowRequest(sheetId: Int, rowIndex: Int, row: List<SheetCellValue>): String {
        val valuesJson = row.joinToString(",") { cellJson(it) }
        return """{"updateCells":{"start":{"sheetId":$sheetId,"rowIndex":$rowIndex,"columnIndex":0},"fields":"userEnteredValue","rows":[{"values":[$valuesJson]}]}}"""
    }

    private fun buildUpdateSingleCellRequest(
        sheetId: Int,
        rowIndex0Based: Int,
        colIndex0Based: Int,
        value: SheetCellValue,
    ): String =
        """{"updateCells":{"start":{"sheetId":$sheetId,"rowIndex":$rowIndex0Based,"columnIndex":$colIndex0Based},"fields":"userEnteredValue","rows":[{"values":[${cellJson(value)}]}]}}"""

    private fun cellJson(value: SheetCellValue): String = when (value) {
        SheetCellValue.Empty -> """{"userEnteredValue":{}}"""
        is SheetCellValue.Text -> """{"userEnteredValue":{"stringValue":${jsonString(value.value)}}}"""
        is SheetCellValue.Num -> """{"userEnteredValue":{"numberValue":${value.value.toPlainString()}}}"""
    }

    private fun wrapRequests(requests: List<String>): String =
        """{"requests":[${requests.joinToString(",")}]}"""

    private fun jsonString(raw: String): String {
        val sb = StringBuilder(raw.length + 2)
        sb.append('"')
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }
}
