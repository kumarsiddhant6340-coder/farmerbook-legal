package `in`.farmerbook.app.data.local

import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.KharchaType
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.StockEntry
import `in`.farmerbook.app.domain.StockType
import `in`.farmerbook.app.domain.StockUnit
import `in`.farmerbook.app.domain.StockUnitFamily
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate

object Phase5EntityMapper {

    fun thresholdGroupKey(farm: String, naam: String, family: StockUnitFamily): String =
        "${NameNormalizer.normalizeKey(farm)}|${NameNormalizer.normalizeKey(naam)}|${family.name}"

    fun toKharchaEntity(
        ownerSub: String,
        entry: KharchaEntry,
        syncStatus: String = SyncStatuses.SYNCED,
        localPhotoPath: String = "",
        photoUploadStatus: String = PhotoStatuses.NONE,
    ) = KharchaEntity(
        ownerSub = ownerSub,
        id = entry.id,
        dinakIso = entry.dinak.toString(),
        farm = entry.farm,
        tarah = entry.tarah.name,
        bhag = entry.bhag,
        vivaran = entry.vivaran,
        rakamStr = entry.rakam.toPlainString(),
        billLink = entry.billLink,
        haalat = entry.haalat.name,
        rev = entry.rev,
        updatedAtIso = entry.updatedAtIso,
        syncStatus = syncStatus,
        localPhotoPath = localPhotoPath,
        photoUploadStatus = photoUploadStatus,
    )

    fun toKharchaDomain(entity: KharchaEntity) = KharchaEntry(
        id = entity.id,
        dinak = runCatching { LocalDate.parse(entity.dinakIso) }.getOrElse { LocalDate.now() },
        farm = entity.farm,
        tarah = if (entity.tarah == KharchaType.PARAPTI.name) KharchaType.PARAPTI else KharchaType.KHARCHA,
        bhag = entity.bhag,
        vivaran = entity.vivaran,
        rakam = entity.rakamStr.toBigDecimalOrNull() ?: BigDecimal.ZERO,
        billLink = entity.billLink,
        haalat = parseStatus(entity.haalat),
        rev = entity.rev,
        updatedAtIso = entity.updatedAtIso,
        isFromStock = false,
    )

    fun toStockEntity(
        ownerSub: String,
        entry: StockEntry,
        syncStatus: String = SyncStatuses.SYNCED,
    ) = StockEntity(
        ownerSub = ownerSub,
        id = entry.id,
        dinakIso = entry.dinak.toString(),
        farm = entry.farm,
        naam = entry.naam,
        tarah = entry.tarah.name,
        matraStr = entry.matra.toPlainString(),
        unitCode = entry.unit.code,
        rateStr = entry.rate?.toPlainString(),
        vivaran = entry.vivaran,
        haalat = entry.haalat.name,
        rev = entry.rev,
        updatedAtIso = entry.updatedAtIso,
        syncStatus = syncStatus,
    )

    fun toStockDomain(entity: StockEntity) = StockEntry(
        id = entity.id,
        dinak = runCatching { LocalDate.parse(entity.dinakIso) }.getOrElse { LocalDate.now() },
        farm = entity.farm,
        naam = entity.naam,
        tarah = if (entity.tarah == StockType.LAGA.name) StockType.LAGA else StockType.AAYA,
        matra = entity.matraStr.toBigDecimalOrNull() ?: BigDecimal.ZERO,
        unit = StockUnit.fromCode(entity.unitCode) ?: StockUnit.KG,
        rate = entity.rateStr?.takeIf { it.isNotBlank() }?.toBigDecimalOrNull(),
        vivaran = entity.vivaran,
        haalat = parseStatus(entity.haalat),
        rev = entity.rev,
        updatedAtIso = entity.updatedAtIso,
    )

    fun kharchaToJson(entry: KharchaEntry): String = JSONObject().apply {
        put("id", entry.id)
        put("dinak", entry.dinak.toString())
        put("farm", entry.farm)
        put("tarah", entry.tarah.name)
        put("bhag", entry.bhag)
        put("vivaran", entry.vivaran)
        put("rakam", entry.rakam.toPlainString())
        put("billLink", entry.billLink)
        put("haalat", entry.haalat.name)
        put("rev", entry.rev)
        put("updatedAtIso", entry.updatedAtIso)
    }.toString()

    fun kharchaFromJson(json: String): KharchaEntry? = runCatching {
        val o = JSONObject(json)
        KharchaEntry(
            id = o.getString("id"),
            dinak = LocalDate.parse(o.getString("dinak")),
            farm = o.optString("farm"),
            tarah = if (o.optString("tarah") == KharchaType.PARAPTI.name) KharchaType.PARAPTI else KharchaType.KHARCHA,
            bhag = o.optString("bhag"),
            vivaran = o.optString("vivaran"),
            rakam = o.optString("rakam").toBigDecimalOrNull() ?: BigDecimal.ZERO,
            billLink = o.optString("billLink"),
            haalat = parseStatus(o.optString("haalat")),
            rev = o.optInt("rev", 1),
            updatedAtIso = o.optString("updatedAtIso"),
            isFromStock = false,
        )
    }.getOrNull()

    fun stockToJson(entry: StockEntry): String = JSONObject().apply {
        put("id", entry.id)
        put("dinak", entry.dinak.toString())
        put("farm", entry.farm)
        put("naam", entry.naam)
        put("tarah", entry.tarah.name)
        put("matra", entry.matra.toPlainString())
        put("unit", entry.unit.code)
        if (entry.rate == null) put("rate", JSONObject.NULL) else put("rate", entry.rate.toPlainString())
        put("vivaran", entry.vivaran)
        put("haalat", entry.haalat.name)
        put("rev", entry.rev)
        put("updatedAtIso", entry.updatedAtIso)
    }.toString()

    fun stockFromJson(json: String): StockEntry? = runCatching {
        val o = JSONObject(json)
        val rate = if (!o.has("rate") || o.isNull("rate")) null
        else o.optString("rate").trim().takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()
        StockEntry(
            id = o.getString("id"),
            dinak = LocalDate.parse(o.getString("dinak")),
            farm = o.optString("farm"),
            naam = o.optString("naam"),
            tarah = if (o.optString("tarah") == StockType.LAGA.name) StockType.LAGA else StockType.AAYA,
            matra = o.optString("matra").toBigDecimalOrNull() ?: BigDecimal.ZERO,
            unit = StockUnit.fromCode(o.optString("unit")) ?: StockUnit.KG,
            rate = rate,
            vivaran = o.optString("vivaran"),
            haalat = parseStatus(o.optString("haalat")),
            rev = o.optInt("rev", 1),
            updatedAtIso = o.optString("updatedAtIso"),
        )
    }.getOrNull()

    private fun parseStatus(raw: String): RecordStatus =
        if (raw == RecordStatus.KACHRA.name) RecordStatus.KACHRA else RecordStatus.CHALU
}
