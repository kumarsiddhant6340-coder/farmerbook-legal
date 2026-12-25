package `in`.farmerbook.app.domain

import java.math.BigDecimal
import java.time.LocalDate

enum class RecordStatus {
    CHALU,
    KACHRA,
}

enum class LineType {
    VARIETY,
    CHHAT,
}

enum class RateUnit {
    KG,
    PETI,
}

enum class KharchaType {
    KHARCHA,
    PARAPTI,
}

enum class StockType {
    AAYA,
    LAGA,
}

enum class StockUnitFamily {
    MASS,      // kg <-> gram (1000)
    VOLUME,    // ltr <-> ml (1000)
    PACKET,
    BORI,
    PIECE,
    DABBA,
}

enum class StockUnit(
    val code: String,
    val family: StockUnitFamily,
    val toBaseFactor: BigDecimal,
    val baseUnitCode: String,
) {
    KG("kg", StockUnitFamily.MASS, BigDecimal("1000"), "gram"),
    GRAM("gram", StockUnitFamily.MASS, BigDecimal.ONE, "gram"),
    LTR("ltr", StockUnitFamily.VOLUME, BigDecimal("1000"), "ml"),
    ML("ml", StockUnitFamily.VOLUME, BigDecimal.ONE, "ml"),
    PACKET("packet", StockUnitFamily.PACKET, BigDecimal.ONE, "packet"),
    BORI("bori", StockUnitFamily.BORI, BigDecimal.ONE, "bori"),
    PIECE("piece", StockUnitFamily.PIECE, BigDecimal.ONE, "piece"),
    DABBA("dabba", StockUnitFamily.DABBA, BigDecimal.ONE, "dabba");

    companion object {
        fun fromCode(code: String): StockUnit? =
            entries.firstOrNull { NameNormalizer.isSameName(it.code, code) }
    }
}

enum class StockHealth {
    KHATAM,
    KAM,
    THEEK,
}

enum class MasterListType {
    PARTY,
    FARM,
    MAAL,
    VARIETY,
    BHAG,
    DAWA,
}

data class BiltiLine(
    val lineId: String,
    val biltiId: String,
    val order: Int,
    val maal: String,
    val prakar: LineType = LineType.VARIETY,
    val variety: String = "",
    val peti: BigDecimal? = null,
    val wajan: BigDecimal? = null,
    val rate: BigDecimal? = null,
    val rateUnit: RateUnit = if (prakar == LineType.CHHAT) RateUnit.PETI else RateUnit.KG,
    val rakam: BigDecimal? = null,
    val rakamManuallyEdited: Boolean = false,
    val haalat: RecordStatus = RecordStatus.CHALU,
    val rev: Int = 1,
)

data class Bilti(
    val biltiId: String,
    val dinak: LocalDate,
    val party: String,
    val farm: String,
    val grahak: String = "",
    val biltiNo: String = "",
    val photoLink: String = "",
    val parapat: BigDecimal? = null,
    val note: String = "",
    val haalat: RecordStatus = RecordStatus.CHALU,
    val rev: Int = 1,
    val updatedAtIso: String = "",
    val lines: List<BiltiLine> = emptyList(),
)

data class KharchaEntry(
    val id: String,
    val dinak: LocalDate,
    val farm: String,
    val tarah: KharchaType,
    val bhag: String,
    val vivaran: String = "",
    val rakam: BigDecimal,
    val billLink: String = "",
    val haalat: RecordStatus = RecordStatus.CHALU,
    val rev: Int = 1,
    val updatedAtIso: String = "",
    val isFromStock: Boolean = false,
)

data class StockEntry(
    val id: String,
    val dinak: LocalDate,
    val farm: String,
    val naam: String,
    val tarah: StockType,
    val matra: BigDecimal,
    val unit: StockUnit,
    val rate: BigDecimal? = null, // null => "pata nahi", NEVER 0
    val vivaran: String = "",
    val haalat: RecordStatus = RecordStatus.CHALU,
    val rev: Int = 1,
    val updatedAtIso: String = "",
    val lowStockThreshold: BigDecimal? = null, // in entry's unit
)

object DefaultMasterLists {
    val initialMaal = listOf(
        "Baigan", "Amrud", "Tamatar", "Mausami",
        "Kohda", "Mircha", "Khira", "Kathal",
        "Lauki", "Gobhi", "Aloo", "Pyaz",
        "Aam", "Kela", "Papita", "Nimbu",
    )

    val initialBaiganVarieties = listOf(
        "Hara", "Kala", "Gulabi", "Ujala",
    )

    val initialKharchaBhag = listOf(
        "Mazdoori",
        "Dawa aur Khad",
        "Beej",
        "Gaadi bhada",
        "Khana",
        "Anya",
    )

    const val DAWA_KHAD_BHAG = "Dawa aur Khad"
}
