package `in`.farmerbook.app.data.demo

import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiLine
import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.KharchaType
import `in`.farmerbook.app.domain.LineType
import `in`.farmerbook.app.domain.RateUnit
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.StockEntry
import `in`.farmerbook.app.domain.StockType
import `in`.farmerbook.app.domain.StockUnit
import java.math.BigDecimal
import java.time.LocalDate

/**
 * 32 realistic FAKE demo Biltis spanning:
 * - Single-crop simple entries (no variety, no chhat)
 * - Variety + Chhat multi-line entries
 * - 2-3 crop combined entries
 * - Blank rate/rakam ("paisa bharna baaki") entries
 * - Advance payment entries (parapat > kul rakam)
 * - Fully paid, partial due, and multi-month Indian FY dates.
 */
object DemoSeedData {

    private fun bd(s: String) = BigDecimal(s)

    fun initialParties(): List<String> = listOf(
        "Kisan Traders",
        "Shanti Mandi",
        "Ganesh Sabzi Bhandar",
        "Suraj Fresh",
        "Mahadev Aarhat",
        "Bharat Fruits",
        "Kaveri Veg Co",
        "Narmada Mandi",
    )

    fun initialFarms(): List<String> = listOf(
        "Purva Farm",
        "Dakshin Bagh",
        "Nadi Kinare",
        "Uttar Plot",
    )

    fun generateBiltis(today: LocalDate = LocalDate.now()): List<Bilti> {
        val list = mutableListOf<Bilti>()

        // 1. Classic multi-crop + Variety + Chhat (today)
        list += Bilti(
            biltiId = "demo-01",
            dinak = today,
            party = "Kisan Traders",
            farm = "Purva Farm",
            grahak = "Ramesh Gupta",
            biltiNo = "201",
            parapat = bd("50000"),
            note = "Subah ki gaadi",
            lines = listOf(
                BiltiLine("d01-l1", "demo-01", 1, "Baigan", LineType.VARIETY, "Hara", bd("90"), bd("1350"), bd("24"), RateUnit.KG, bd("32400")),
                BiltiLine("d01-l2", "demo-01", 2, "Baigan", LineType.VARIETY, "Gulabi", bd("51"), bd("765"), bd("23"), RateUnit.KG, bd("17595")),
                BiltiLine("d01-l3", "demo-01", 3, "Baigan", LineType.VARIETY, "Kala", bd("20"), bd("300"), bd("24"), RateUnit.KG, bd("7200")),
                BiltiLine("d01-l4", "demo-01", 4, "Baigan", LineType.CHHAT, "", bd("10"), bd("150"), bd("50"), RateUnit.PETI, bd("500")),
                BiltiLine("d01-l5", "demo-01", 5, "Amrud", LineType.VARIETY, "", bd("40"), bd("800"), bd("30"), RateUnit.KG, bd("24000")),
            ),
        )

        // 2. Simple single-crop (today) - fully paid
        list += simpleBilti("demo-02", today, "Shanti Mandi", "Dakshin Bagh", "202", "Tamatar", 60, 1200, "18", "21600")

        // 3. Pending blank rate/rakam (today)
        list += Bilti(
            biltiId = "demo-03",
            dinak = today,
            party = "Ganesh Sabzi Bhandar",
            farm = "Nadi Kinare",
            biltiNo = "203",
            parapat = null,
            note = "Rate shaam ko milega",
            lines = listOf(
                BiltiLine("d03-l1", "demo-03", 1, "Khira", LineType.VARIETY, "", bd("35"), bd("525"), null, RateUnit.KG, null),
            ),
        )

        // 4. Advance payment (yesterday)
        list += simpleBilti("demo-04", today.minusDays(1), "Suraj Fresh", "Purva Farm", "204", "Amrud", 45, 900, "32", "35000")

        // 5. Three-crop combined bilti (yesterday)
        list += Bilti(
            biltiId = "demo-05",
            dinak = today.minusDays(1),
            party = "Mahadev Aarhat",
            farm = "Uttar Plot",
            biltiNo = "205",
            parapat = bd("20000"),
            lines = listOf(
                BiltiLine("d05-l1", "demo-05", 1, "Lauki", LineType.VARIETY, "", bd("30"), bd("600"), bd("14"), RateUnit.KG, bd("8400")),
                BiltiLine("d05-l2", "demo-05", 2, "Mircha", LineType.VARIETY, "", bd("20"), bd("300"), bd("45"), RateUnit.KG, bd("13500")),
                BiltiLine("d05-l3", "demo-05", 3, "Gobhi", LineType.VARIETY, "", bd("25"), bd("500"), bd("22"), RateUnit.KG, bd("11000")),
            ),
        )

        // 6. Variety + Chhat + blank Gulabi rate (2 days ago)
        list += Bilti(
            biltiId = "demo-06",
            dinak = today.minusDays(2),
            party = "Kisan Traders",
            farm = "Purva Farm",
            biltiNo = "206",
            parapat = bd("15000"),
            lines = listOf(
                BiltiLine("d06-l1", "demo-06", 1, "Baigan", LineType.VARIETY, "Hara", bd("40"), bd("600"), bd("25"), RateUnit.KG, bd("15000")),
                BiltiLine("d06-l2", "demo-06", 2, "Baigan", LineType.VARIETY, "Gulabi", bd("22"), bd("330"), null, RateUnit.KG, null),
                BiltiLine("d06-l3", "demo-06", 3, "Baigan", LineType.CHHAT, "", bd("6"), bd("90"), bd("40"), RateUnit.PETI, bd("240")),
            ),
        )

        // 7-32. Rich spread across current month and earlier FY months
        data class Spec(
            val id: String,
            val daysAgo: Long,
            val party: String,
            val farm: String,
            val no: String,
            val maal: String,
            val peti: Int,
            val wajan: Int,
            val rate: String?,
            val parapat: String?,
            val extraVariety: String = "",
            val chhatPeti: Int = 0,
            val secondMaal: String? = null,
        )

        val specs = listOf(
            Spec("demo-07", 3, "Bharat Fruits", "Dakshin Bagh", "207", "Aam", 50, 1000, "65", "65000"),
            Spec("demo-08", 4, "Kaveri Veg Co", "Nadi Kinare", "208", "Aloo", 80, 2000, "15", "20000"),
            Spec("demo-09", 5, "Narmada Mandi", "Uttar Plot", "209", "Pyaz", 70, 1750, "19", "33250"),
            Spec("demo-10", 6, "Shanti Mandi", "Purva Farm", "210", "Baigan", 55, 825, "22", "12000", extraVariety = "Kala", chhatPeti = 5),
            Spec("demo-11", 7, "Ganesh Sabzi Bhandar", "Dakshin Bagh", "211", "Tamatar", 48, 960, "20", "19200", secondMaal = "Mircha"),
            Spec("demo-12", 8, "Suraj Fresh", "Nadi Kinare", "212", "Kela", 65, 1300, "26", "30000"),
            Spec("demo-13", 9, "Kisan Traders", "Uttar Plot", "213", "Mausami", 40, 800, null, "5000"), // blank rate with partial advance
            Spec("demo-14", 10, "Mahadev Aarhat", "Purva Farm", "214", "Kohda", 38, 950, "11", "10450"),
            Spec("demo-15", 12, "Bharat Fruits", "Dakshin Bagh", "215", "Papita", 52, 1040, "28", "34000"), // advance
            Spec("demo-16", 14, "Kaveri Veg Co", "Nadi Kinare", "216", "Kathal", 30, 750, "34", "15000", secondMaal = "Lauki"),
            Spec("demo-17", 15, "Narmada Mandi", "Uttar Plot", "217", "Nimbu", 25, 375, "70", "26250"),
            Spec("demo-18", 18, "Shanti Mandi", "Purva Farm", "218", "Baigan", 44, 660, "21", "10000", extraVariety = "Ujala", chhatPeti = 4),
            Spec("demo-19", 20, "Ganesh Sabzi Bhandar", "Dakshin Bagh", "219", "Amrud", 62, 1240, "29", "35960"),
            Spec("demo-20", 22, "Suraj Fresh", "Nadi Kinare", "220", "Tamatar", 75, 1500, "16", "18000", chhatPeti = 8),
            Spec("demo-21", 25, "Kisan Traders", "Uttar Plot", "221", "Gobhi", 40, 800, null, null), // blank rate
            Spec("demo-22", 28, "Mahadev Aarhat", "Purva Farm", "222", "Mircha", 32, 480, "48", "23040"),
            Spec("demo-23", 32, "Bharat Fruits", "Dakshin Bagh", "223", "Aam", 58, 1160, "60", "50000", secondMaal = "Amrud"),
            Spec("demo-24", 38, "Kaveri Veg Co", "Nadi Kinare", "224", "Khira", 46, 690, "23", "15870"),
            Spec("demo-25", 45, "Narmada Mandi", "Uttar Plot", "225", "Aloo", 90, 2250, "14", "31500"),
            Spec("demo-26", 52, "Shanti Mandi", "Purva Farm", "226", "Pyaz", 64, 1600, "21", "40000"), // advance
            Spec("demo-27", 60, "Ganesh Sabzi Bhandar", "Dakshin Bagh", "227", "Baigan", 50, 750, "20", "9000", extraVariety = "Hara", chhatPeti = 6),
            Spec("demo-28", 74, "Suraj Fresh", "Nadi Kinare", "228", "Papita", 42, 840, "27", "22680"),
            Spec("demo-29", 88, "Kisan Traders", "Uttar Plot", "229", "Lauki", 56, 1120, "13", "14560", secondMaal = "Kohda"),
            Spec("demo-30", 102, "Mahadev Aarhat", "Purva Farm", "230", "Tamatar", 72, 1440, "17", "15000"),
            Spec("demo-31", 120, "Bharat Fruits", "Dakshin Bagh", "231", "Mausami", 48, 960, "35", "33600"),
            Spec("demo-32", 145, "Kaveri Veg Co", "Nadi Kinare", "232", "Kela", 60, 1200, "24", "20000", secondMaal = "Nimbu"),
        )

        for (s in specs) {
            val lines = mutableListOf<BiltiLine>()
            val rakam = s.rate?.let { bd(it).multiply(bd(s.wajan.toString())) }
            lines += BiltiLine(
                lineId = "${s.id}-l1",
                biltiId = s.id,
                order = 1,
                maal = s.maal,
                prakar = LineType.VARIETY,
                variety = s.extraVariety,
                peti = bd(s.peti.toString()),
                wajan = bd(s.wajan.toString()),
                rate = s.rate?.let(::bd),
                rateUnit = RateUnit.KG,
                rakam = rakam,
            )
            var nextOrder = 2
            if (s.chhatPeti > 0) {
                val cw = s.chhatPeti * 15
                lines += BiltiLine(
                    lineId = "${s.id}-ch",
                    biltiId = s.id,
                    order = nextOrder++,
                    maal = s.maal,
                    prakar = LineType.CHHAT,
                    variety = "",
                    peti = bd(s.chhatPeti.toString()),
                    wajan = bd(cw.toString()),
                    rate = bd("45"),
                    rateUnit = RateUnit.PETI,
                    rakam = bd((s.chhatPeti * 45).toString()),
                )
            }
            if (s.secondMaal != null) {
                lines += BiltiLine(
                    lineId = "${s.id}-l2",
                    biltiId = s.id,
                    order = nextOrder,
                    maal = s.secondMaal,
                    prakar = LineType.VARIETY,
                    variety = "",
                    peti = bd("18"),
                    wajan = bd("360"),
                    rate = bd("28"),
                    rateUnit = RateUnit.KG,
                    rakam = bd("10080"),
                )
            }
            list += Bilti(
                biltiId = s.id,
                dinak = today.minusDays(s.daysAgo),
                party = s.party,
                farm = s.farm,
                biltiNo = s.no,
                parapat = s.parapat?.let(::bd),
                haalat = RecordStatus.CHALU,
                lines = lines,
            )
        }

        return list.sortedWith(compareByDescending<Bilti> { it.dinak }.thenByDescending { it.biltiNo })
    }

    private fun simpleBilti(
        id: String,
        dinak: LocalDate,
        party: String,
        farm: String,
        no: String,
        maal: String,
        peti: Int,
        wajan: Int,
        rate: String,
        parapat: String,
    ): Bilti {
        val rakam = bd(rate).multiply(bd(wajan.toString()))
        return Bilti(
            biltiId = id,
            dinak = dinak,
            party = party,
            farm = farm,
            biltiNo = no,
            parapat = bd(parapat),
            lines = listOf(
                BiltiLine(
                    lineId = "$id-l1",
                    biltiId = id,
                    order = 1,
                    maal = maal,
                    prakar = LineType.VARIETY,
                    variety = "",
                    peti = bd(peti.toString()),
                    wajan = bd(wajan.toString()),
                    rate = bd(rate),
                    rateUnit = RateUnit.KG,
                    rakam = rakam,
                )
            ),
        )
    }

    fun generateKharchas(today: LocalDate = LocalDate.now()): List<KharchaEntry> = listOf(
        KharchaEntry(
            id = "dk-01",
            dinak = today,
            farm = "Purva Farm",
            tarah = KharchaType.PARAPTI,
            bhag = "Anya",
            vivaran = "Ghar se nagad jama",
            rakam = bd("15000"),
        ),
        KharchaEntry(
            id = "dk-02",
            dinak = today,
            farm = "Purva Farm",
            tarah = KharchaType.KHARCHA,
            bhag = "Mazdoori",
            vivaran = "Todai mazdoori 4 log",
            rakam = bd("1600"),
        ),
        KharchaEntry(
            id = "dk-03",
            dinak = today.minusDays(1),
            farm = "Dakshin Bagh",
            tarah = KharchaType.KHARCHA,
            bhag = "Gaadi bhada",
            vivaran = "Mandi tempo bhada",
            rakam = bd("1200"),
        ),
        KharchaEntry(
            id = "dk-04",
            dinak = today.minusDays(2),
            farm = "Purva Farm",
            tarah = KharchaType.KHARCHA,
            bhag = "Beej",
            vivaran = "Tamatar hybrid beej",
            rakam = bd("2400"),
        ),
        KharchaEntry(
            id = "dk-05",
            dinak = today.minusDays(4),
            farm = "Nadi Kinare",
            tarah = KharchaType.KHARCHA,
            bhag = "Khana",
            vivaran = "Chai-paani mazdoor",
            rakam = bd("450"),
        ),
        KharchaEntry(
            id = "dk-06",
            dinak = today.minusDays(6),
            farm = "Dakshin Bagh",
            tarah = KharchaType.PARAPTI,
            bhag = "Anya",
            vivaran = "Purana udhaar wapas",
            rakam = bd("5000"),
        ),
    )

    fun generateStocks(today: LocalDate = LocalDate.now()): List<StockEntry> = listOf(
        // 1. Purva Farm - Urea (MASS: kg/gram FIFO with two rates) -> THEEK
        StockEntry("ds-01", today.minusDays(12), "Purva Farm", "Urea Khad", StockType.AAYA, bd("10"), StockUnit.KG, bd("100"), "Pehli lot"),
        StockEntry("ds-02", today.minusDays(6), "Purva Farm", "Urea Khad", StockType.AAYA, bd("10"), StockUnit.KG, bd("120"), "Nayi lot"),
        StockEntry("ds-03", today.minusDays(2), "Purva Farm", "Urea Khad", StockType.LAGA, bd("15"), StockUnit.KG, null, "Bigha 1 aur 2"),

        // 2. Dakshin Bagh - Neem Oil (VOLUME: ltr + ml conversion) -> KAM
        StockEntry("ds-04", today.minusDays(10), "Dakshin Bagh", "Neem Tel", StockType.AAYA, bd("1"), StockUnit.LTR, bd("600"), "Organic spray"),
        StockEntry("ds-05", today.minusDays(3), "Dakshin Bagh", "Neem Tel", StockType.LAGA, bd("850"), StockUnit.ML, null, "Subah spray"),

        // 3. Purva Farm - Coragen (PACKET: never mixes with kg/ltr) -> KHATAM
        StockEntry("ds-06", today.minusDays(14), "Purva Farm", "Keetnashak Spray", StockType.AAYA, bd("4"), StockUnit.PACKET, bd("250"), "Chhote packet"),
        StockEntry("ds-07", today.minusDays(5), "Purva Farm", "Keetnashak Spray", StockType.LAGA, bd("4"), StockUnit.PACKET, null, "Poora khatam"),

        // 4. Nadi Kinare - DAP (blank rate => "pata nahi", NEVER 0)
        StockEntry("ds-08", today.minusDays(4), "Nadi Kinare", "DAP Khad", StockType.AAYA, bd("5"), StockUnit.BORI, null, "Bill baad me milega"),
        StockEntry("ds-09", today.minusDays(1), "Nadi Kinare", "DAP Khad", StockType.LAGA, bd("2"), StockUnit.BORI, null, "Khet taiyaari"),
    )
}
