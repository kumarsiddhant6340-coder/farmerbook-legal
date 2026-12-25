package `in`.farmerbook.app.domain

/**
 * Canonical Google Sheet schema matching Section 3 of the FarmerBook spec.
 * Pure Kotlin (no Android imports).
 * Columns are ALWAYS resolved by header name, never by fixed column index.
 */
object SheetSchema {

    const val SCHEMA_VERSION = "1"
    const val LOCALE = "en_IN"
    const val TIME_ZONE = "Asia/Kolkata"

    // Drive appProperties tags so app recognizes ONLY its own files
    const val PROP_TYPE = "farmerbook_type"
    const val PROP_TYPE_SHEET = "hisaab_sheet"
    const val PROP_TYPE_BACKUP = "BACKUP"
    const val PROP_TYPE_PHOTO_ROOT = "photo_root"
    const val PROP_TYPE_PHOTO_BILTI = "photo_bilti"
    const val PROP_TYPE_PHOTO_BILL = "photo_bill"
    const val PROP_SETUP_ID = "farmerbook_setup_id"

    const val TAB_BILTI = "Bilti"
    const val TAB_BILTI_LINE = "Bilti Line"
    const val TAB_KHARCHA = "Kharcha"
    const val TAB_STOCK = "Stock"
    const val TAB_SUCHI = "Suchi"
    const val TAB_SETTINGS = "Settings"
    const val TAB_BADLAV_LOG = "Badlav Log"

    val BILTI_HEADERS = listOf(
        "BiltiID", "Dinak", "Party", "Farm", "Grahak", "Bilti No",
        "Photo Link", "Kul Peti", "Kul Wajan", "Kul Rakam", "Parapat",
        "Note", "Haalat", "Rev", "Badla Kab",
    )

    val BILTI_LINE_HEADERS = listOf(
        "LineID", "BiltiID", "Kram", "Maal", "Prakar", "Variety",
        "Peti", "Wajan", "Rate", "Rate Unit", "Rakam", "Haalat", "Rev",
    )

    val KHARCHA_HEADERS = listOf(
        "ID", "Dinak", "Farm", "Tarah", "Bhag", "Vivaran",
        "Rakam", "Bill Link", "Haalat", "Rev", "Badla Kab",
    )

    val STOCK_HEADERS = listOf(
        "ID", "Dinak", "Farm", "Naam", "Tarah", "Matra",
        "Unit", "Rate", "Vivaran", "Haalat", "Rev", "Badla Kab",
    )

    val SUCHI_HEADERS = listOf(
        "Tarah", "Naam", "Kis Maal Ki", "Mobile", "Chalu", "Kram",
    )

    val SETTINGS_HEADERS = listOf("Naam", "Value")

    val BADLAV_LOG_HEADERS = listOf(
        "Samay", "Kahan", "ID", "Kya", "Purana", "Naya",
    )

    val ALL_TABS: List<Pair<String, List<String>>> = listOf(
        TAB_BILTI to BILTI_HEADERS,
        TAB_BILTI_LINE to BILTI_LINE_HEADERS,
        TAB_KHARCHA to KHARCHA_HEADERS,
        TAB_STOCK to STOCK_HEADERS,
        TAB_SUCHI to SUCHI_HEADERS,
        TAB_SETTINGS to SETTINGS_HEADERS,
        TAB_BADLAV_LOG to BADLAV_LOG_HEADERS,
    )

    fun initialSettingsRows(businessName: String): List<List<String>> = listOf(
        listOf("schemaVersion", SCHEMA_VERSION),
        listOf("vyaparNaam", businessName),
        listOf("locale", LOCALE),
        listOf("timeZone", TIME_ZONE),
    )

    fun initialSuchiRows(): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var order = 1
        DefaultMasterLists.initialMaal.forEach { maal ->
            rows += listOf("MAAL", maal, "", "", "HAAN", (order++).toString())
        }
        DefaultMasterLists.initialBaiganVarieties.forEach { v ->
            rows += listOf("VARIETY", v, "Baigan", "", "HAAN", (order++).toString())
        }
        DefaultMasterLists.initialKharchaBhag.forEach { bhag ->
            rows += listOf("BHAG", bhag, "", "", "HAAN", (order++).toString())
        }
        return rows
    }
}
