package `in`.farmerbook.app.data.local

import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiLine
import `in`.farmerbook.app.domain.LineType
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RateUnit
import `in`.farmerbook.app.domain.RecordStatus
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate

object BiltiEntityMapper {

    fun toEntityPair(
        ownerSub: String,
        bilti: Bilti,
        syncStatus: String = SyncStatuses.SYNCED,
        localPhotoPath: String = "",
        photoUploadStatus: String = PhotoStatuses.NONE,
    ): Pair<BiltiEntity, List<BiltiLineEntity>> {
        val header = BiltiEntity(
            ownerSub = ownerSub,
            biltiId = bilti.biltiId,
            dinakIso = bilti.dinak.toString(),
            party = bilti.party,
            farm = bilti.farm,
            grahak = bilti.grahak,
            biltiNo = bilti.biltiNo,
            photoLink = bilti.photoLink,
            parapatStr = bilti.parapat?.toPlainString(),
            note = bilti.note,
            haalat = bilti.haalat.name,
            rev = bilti.rev,
            updatedAtIso = bilti.updatedAtIso,
            syncStatus = syncStatus,
            localPhotoPath = localPhotoPath,
            photoUploadStatus = photoUploadStatus,
        )
        val lines = bilti.lines.mapIndexed { idx, line ->
            BiltiLineEntity(
                ownerSub = ownerSub,
                lineId = line.lineId,
                biltiId = bilti.biltiId,
                orderIndex = if (line.order > 0) line.order else idx + 1,
                maal = line.maal,
                prakar = line.prakar.name,
                variety = line.variety,
                petiStr = line.peti?.toPlainString(),
                wajanStr = line.wajan?.toPlainString(),
                rateStr = line.rate?.toPlainString(),
                rateUnit = line.rateUnit.name,
                rakamStr = line.rakam?.toPlainString(),
                rakamManuallyEdited = line.rakamManuallyEdited,
                haalat = line.haalat.name,
                rev = line.rev,
            )
        }
        return header to lines
    }

    fun toDomain(
        entity: BiltiEntity,
        lines: List<BiltiLineEntity>,
    ): Bilti = Bilti(
        biltiId = entity.biltiId,
        dinak = runCatching { LocalDate.parse(entity.dinakIso) }.getOrElse { LocalDate.now() },
        party = entity.party,
        farm = entity.farm,
        grahak = entity.grahak,
        biltiNo = entity.biltiNo,
        photoLink = entity.photoLink,
        parapat = entity.parapatStr?.takeIf { it.isNotBlank() }?.toBigDecimalOrNull(),
        note = entity.note,
        haalat = parseStatus(entity.haalat),
        rev = entity.rev,
        updatedAtIso = entity.updatedAtIso,
        lines = lines.sortedBy { it.orderIndex }.map { l ->
            BiltiLine(
                lineId = l.lineId,
                biltiId = l.biltiId,
                order = l.orderIndex,
                maal = l.maal,
                prakar = if (l.prakar == LineType.CHHAT.name) LineType.CHHAT else LineType.VARIETY,
                variety = l.variety,
                peti = l.petiStr?.takeIf { it.isNotBlank() }?.toBigDecimalOrNull(),
                wajan = l.wajanStr?.takeIf { it.isNotBlank() }?.toBigDecimalOrNull(),
                rate = l.rateStr?.takeIf { it.isNotBlank() }?.toBigDecimalOrNull(),
                rateUnit = if (l.rateUnit == RateUnit.PETI.name) RateUnit.PETI else RateUnit.KG,
                rakam = l.rakamStr?.takeIf { it.isNotBlank() }?.toBigDecimalOrNull(),
                rakamManuallyEdited = l.rakamManuallyEdited,
                haalat = parseStatus(l.haalat),
                rev = l.rev,
            )
        },
    )

    fun suchiKeyId(ownerSub: String, tarah: String, naam: String): String =
        "$ownerSub|${tarah.uppercase()}|${NameNormalizer.normalizeKey(naam)}"

    fun biltiToJson(bilti: Bilti): String = JSONObject().apply {
        put("biltiId", bilti.biltiId)
        put("dinak", bilti.dinak.toString())
        put("party", bilti.party)
        put("farm", bilti.farm)
        put("grahak", bilti.grahak)
        put("biltiNo", bilti.biltiNo)
        put("photoLink", bilti.photoLink)
        putNullableDecimal("parapat", bilti.parapat)
        put("note", bilti.note)
        put("haalat", bilti.haalat.name)
        put("rev", bilti.rev)
        put("updatedAtIso", bilti.updatedAtIso)
        put("lines", JSONArray().apply {
            bilti.lines.forEach { l ->
                put(JSONObject().apply {
                    put("lineId", l.lineId)
                    put("biltiId", l.biltiId)
                    put("order", l.order)
                    put("maal", l.maal)
                    put("prakar", l.prakar.name)
                    put("variety", l.variety)
                    putNullableDecimal("peti", l.peti)
                    putNullableDecimal("wajan", l.wajan)
                    putNullableDecimal("rate", l.rate)
                    put("rateUnit", l.rateUnit.name)
                    putNullableDecimal("rakam", l.rakam)
                    put("rakamManuallyEdited", l.rakamManuallyEdited)
                    put("haalat", l.haalat.name)
                    put("rev", l.rev)
                })
            }
        })
    }.toString()

    fun biltiFromJson(json: String): Bilti? = runCatching {
        val o = JSONObject(json)
        val linesArr = o.optJSONArray("lines") ?: JSONArray()
        val lines = buildList {
            for (i in 0 until linesArr.length()) {
                val lo = linesArr.getJSONObject(i)
                add(
                    BiltiLine(
                        lineId = lo.getString("lineId"),
                        biltiId = lo.getString("biltiId"),
                        order = lo.optInt("order", i + 1),
                        maal = lo.optString("maal"),
                        prakar = if (lo.optString("prakar") == LineType.CHHAT.name) LineType.CHHAT else LineType.VARIETY,
                        variety = lo.optString("variety"),
                        peti = lo.optNullableDecimal("peti"),
                        wajan = lo.optNullableDecimal("wajan"),
                        rate = lo.optNullableDecimal("rate"),
                        rateUnit = if (lo.optString("rateUnit") == RateUnit.PETI.name) RateUnit.PETI else RateUnit.KG,
                        rakam = lo.optNullableDecimal("rakam"),
                        rakamManuallyEdited = lo.optBoolean("rakamManuallyEdited", false),
                        haalat = parseStatus(lo.optString("haalat")),
                        rev = lo.optInt("rev", 1),
                    )
                )
            }
        }
        Bilti(
            biltiId = o.getString("biltiId"),
            dinak = LocalDate.parse(o.getString("dinak")),
            party = o.optString("party"),
            farm = o.optString("farm"),
            grahak = o.optString("grahak"),
            biltiNo = o.optString("biltiNo"),
            photoLink = o.optString("photoLink"),
            parapat = o.optNullableDecimal("parapat"),
            note = o.optString("note"),
            haalat = parseStatus(o.optString("haalat")),
            rev = o.optInt("rev", 1),
            updatedAtIso = o.optString("updatedAtIso"),
            lines = lines,
        )
    }.getOrNull()

    fun suchiListToJson(items: List<Triple<String, String, String>>): String = JSONArray().apply {
        items.forEach { (tarah, naam, parentMaal) ->
            put(JSONObject().apply {
                put("tarah", tarah)
                put("naam", naam)
                put("parentMaal", parentMaal)
            })
        }
    }.toString()

    fun suchiListFromJson(json: String): List<Triple<String, String, String>> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(Triple(o.getString("tarah"), o.getString("naam"), o.optString("parentMaal")))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun JSONObject.putNullableDecimal(key: String, value: BigDecimal?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value.toPlainString())
    }

    private fun JSONObject.optNullableDecimal(key: String): BigDecimal? {
        if (!has(key) || isNull(key)) return null
        val s = optString(key).trim()
        return if (s.isEmpty()) null else s.toBigDecimalOrNull()
    }

    private fun parseStatus(raw: String): RecordStatus =
        if (raw == RecordStatus.KACHRA.name) RecordStatus.KACHRA else RecordStatus.CHALU
}
