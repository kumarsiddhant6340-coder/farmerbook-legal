package `in`.farmerbook.app.ui.viewmodel

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import `in`.farmerbook.app.R
import `in`.farmerbook.app.data.auth.AuthSignInResult
import `in`.farmerbook.app.data.auth.DriveAuthorizationOutcome
import `in`.farmerbook.app.data.auth.GoogleAuthManager
import `in`.farmerbook.app.data.auth.GoogleSessionData
import `in`.farmerbook.app.data.auth.SecureSessionStore
import `in`.farmerbook.app.data.demo.DemoRepository
import `in`.farmerbook.app.data.google.DriveDiscoveryResult
import `in`.farmerbook.app.data.google.DriveSheetCandidate
import `in`.farmerbook.app.data.google.GoogleSheetService
import `in`.farmerbook.app.data.google.SheetBackupResult
import `in`.farmerbook.app.data.google.SheetCreateResult
import `in`.farmerbook.app.data.google.SheetReadResult
import `in`.farmerbook.app.data.local.SyncQueueEntity
import `in`.farmerbook.app.data.notifications.LowStockNotifier
import `in`.farmerbook.app.data.pdf.FarmerBookPdfGenerator
import `in`.farmerbook.app.data.pdf.PdfReportSpec
import `in`.farmerbook.app.data.pdf.PdfShareHelper
import `in`.farmerbook.app.data.photo.PhotoProcessor
import `in`.farmerbook.app.data.preferences.AppLanguage
import `in`.farmerbook.app.data.preferences.AppPreferences
import `in`.farmerbook.app.data.preferences.AppThemeMode
import `in`.farmerbook.app.data.preferences.UserPreferences
import `in`.farmerbook.app.data.sync.LocalBiltiMeta
import `in`.farmerbook.app.data.sync.RealSheetRepository
import `in`.farmerbook.app.data.sync.SyncRunResult
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiCalculator
import `in`.farmerbook.app.domain.BiltiSummary
import `in`.farmerbook.app.domain.DefaultMasterLists
import `in`.farmerbook.app.domain.GroupReportRow
import `in`.farmerbook.app.domain.JaanchEngine
import `in`.farmerbook.app.domain.JaanchIssue
import `in`.farmerbook.app.domain.JaanchIssueType
import `in`.farmerbook.app.domain.KharchaCalculator
import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.KharchaSummary
import `in`.farmerbook.app.domain.MaalSummary
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RawSheetNumberError
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.StockBalance
import `in`.farmerbook.app.domain.StockEntry
import `in`.farmerbook.app.domain.StockFifoCalculator
import `in`.farmerbook.app.domain.StockType
import `in`.farmerbook.app.domain.StockUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.UUID

enum class DataSourceMode {
    DEMO,
    REAL_SHEET,
}

enum class MainTab {
    HOME, BIKRI, HISAB, KHARCHA, STOCK
}

enum class DateFilterMode {
    TODAY, THIS_MONTH, THIS_FY, ALL, CUSTOM
}

enum class HisabTab {
    PARTY, FARM, MAAL, DAY, MONTH
}

sealed class OverlayScreen {
    data object None : OverlayScreen()
    data class BiltiDetail(val biltiId: String) : OverlayScreen()
    data class BiltiForm(val editBiltiId: String? = null) : OverlayScreen()
    data object Settings : OverlayScreen()
    data object Trash : OverlayScreen()
    data object Jaanch : OverlayScreen()
    data class HisabDetail(val tab: HisabTab, val key: String, val label: String) : OverlayScreen()
}

sealed class RealSheetFlowState {
    data object Idle : RealSheetFlowState()
    data object MissingClientId : RealSheetFlowState()
    data object SigningIn : RealSheetFlowState()
    data object NeedsDriveExplainer : RealSheetFlowState()
    data class DriveDenied(val code: String = "", val detail: String = "") : RealSheetFlowState()
    data class AuthFailed(val code: String, val detail: String = "") : RealSheetFlowState()
    data object SearchingSheets : RealSheetFlowState()
    data class PickSheet(val sheets: List<DriveSheetCandidate>) : RealSheetFlowState()
    data class NeedsBusinessName(
        val suggestedName: String = "",
        val allowCreateWhenTrashed: Boolean = false,
    ) : RealSheetFlowState()
    data object CreatingSheet : RealSheetFlowState()
    data object ReadingSheet : RealSheetFlowState()
    data class TrashedSheet(val sheet: DriveSheetCandidate) : RealSheetFlowState()
    data object MissingOrRevoked : RealSheetFlowState()
    data object TokenExpired : RealSheetFlowState()
    data object ErrorNetwork : RealSheetFlowState()
    data object Connected : RealSheetFlowState()
}

/**
 * STRICTLY isolated real Google Sheet state — NEVER shares collections with DemoRepository.
 * Completely reset on logout or Google account switch.
 */
data class RealSheetDataState(
    val flowState: RealSheetFlowState = RealSheetFlowState.Idle,
    val session: GoogleSessionData = GoogleSessionData(),
    val biltis: List<Bilti> = emptyList(),
    val metaById: Map<String, LocalBiltiMeta> = emptyMap(),
    val kharchas: List<KharchaEntry> = emptyList(),
    val kharchaMetaById: Map<String, LocalBiltiMeta> = emptyMap(),
    val stocks: List<StockEntry> = emptyList(),
    val stockSyncStatusById: Map<String, String> = emptyMap(),
    val stockThresholdsByGroupKey: Map<String, BigDecimal> = emptyMap(),
    val parties: List<String> = emptyList(),
    val farms: List<String> = emptyList(),
    val maals: List<String> = DefaultMasterLists.initialMaal,
    val bhags: List<String> = DefaultMasterLists.initialKharchaBhag,
    val varietiesByMaal: Map<String, List<String>> = emptyMap(),
    val rawNumberErrors: List<RawSheetNumberError> = emptyList(),
    val storedTotalsByBiltiId: Map<String, BigDecimal> = emptyMap(),
    val pendingDataCount: Int = 0,
    val failedDataCount: Int = 0,
    val pendingPhotoCount: Int = 0,
    val conflictItems: List<SyncQueueEntity> = emptyList(),
    val activeConflictQueueId: String? = null,
    val logoutWarningPendingCount: Int? = null,
    val accountDeleteStep: AccountDeleteStep = AccountDeleteStep.None,
    val isSyncing: Boolean = false,
    val isBackingUp: Boolean = false,
    val isOnline: Boolean = true,
    val showReadOnlyPhase3Dialog: Boolean = false,
    val isRefreshing: Boolean = false,
)

sealed class AccountDeleteStep {
    data object None : AccountDeleteStep()
    data class ConfirmLocalWipe(val pendingCount: Int) : AccountDeleteStep()
    data object ChooseDriveAction : AccountDeleteStep()
    data object InProgress : AccountDeleteStep()
}

data class BikriFilterState(
    val query: String = "",
    val pendingAmountOnly: Boolean = false,
    val hasDueOnly: Boolean = false,
    val selectedParty: String? = null,
    val selectedFarm: String? = null,
    val selectedMaal: String? = null,
    val dateFilterMode: DateFilterMode = DateFilterMode.ALL,
    val customStart: LocalDate? = null,
    val customEnd: LocalDate? = null,
) {
    val hasActiveFilter: Boolean
        get() = query.isNotBlank() || pendingAmountOnly || hasDueOnly ||
            selectedParty != null || selectedFarm != null || selectedMaal != null ||
            dateFilterMode != DateFilterMode.ALL
}

data class FarmerBookUiState(
    val prefs: UserPreferences = UserPreferences(),
    val dataSourceMode: DataSourceMode = DataSourceMode.DEMO,
    val realSheetFlowState: RealSheetFlowState = RealSheetFlowState.Idle,
    val connectedSheetName: String = "",
    val connectedSpreadsheetId: String = "",
    val connectedAccountEmail: String = "",
    val realRawNumberErrorCount: Int = 0,
    val isRefreshingSheet: Boolean = false,
    val isBackingUpSheet: Boolean = false,
    val showReadOnlyPhase3Dialog: Boolean = false,
    val activeTab: MainTab = MainTab.HOME,
    val overlayStack: List<OverlayScreen> = emptyList(),
    val homeDateMode: DateFilterMode = DateFilterMode.THIS_MONTH,
    val homeCustomStart: LocalDate? = null,
    val homeCustomEnd: LocalDate? = null,
    val bikriFilter: BikriFilterState = BikriFilterState(),
    val hisabTab: HisabTab = HisabTab.PARTY,
    val allBiltis: List<Bilti> = emptyList(),
    val syncMetaById: Map<String, LocalBiltiMeta> = emptyMap(),
    val allKharchas: List<KharchaEntry> = emptyList(),
    val kharchaMetaById: Map<String, LocalBiltiMeta> = emptyMap(),
    val allStocks: List<StockEntry> = emptyList(),
    val stockSyncStatusById: Map<String, String> = emptyMap(),
    val stockThresholdsByGroupKey: Map<String, BigDecimal> = emptyMap(),
    val stockBalances: List<StockBalance> = emptyList(),
    val kharchaDateMode: DateFilterMode = DateFilterMode.THIS_MONTH,
    val kharchaCustomStart: LocalDate? = null,
    val kharchaCustomEnd: LocalDate? = null,
    val kharchaFarmFilter: String? = null,
    val showKharchaForm: Boolean = false,
    val editingKharcha: KharchaEntry? = null,
    val showStockForm: Boolean = false,
    val editingStock: StockEntry? = null,
    val pendingDataCount: Int = 0,
    val failedDataCount: Int = 0,
    val pendingPhotoCount: Int = 0,
    val conflictItems: List<SyncQueueEntity> = emptyList(),
    val activeConflict: SyncQueueEntity? = null,
    val logoutWarningPendingCount: Int? = null,
    val accountDeleteStep: AccountDeleteStep = AccountDeleteStep.None,
    val isSyncing: Boolean = false,
    val isOnline: Boolean = true,
    val parties: List<String> = emptyList(),
    val farms: List<String> = emptyList(),
    val maals: List<String> = emptyList(),
    val bhags: List<String> = DefaultMasterLists.initialKharchaBhag,
    val varietiesByMaal: Map<String, List<String>> = emptyMap(),
    val summariesById: Map<String, BiltiSummary> = emptyMap(),
    val jaanchIssues: List<JaanchIssue> = emptyList(),
    val snackbarMessageRes: Int? = null,
    val today: LocalDate = LocalDate.now(),
) {
    val isRealSheetMode: Boolean get() = dataSourceMode == DataSourceMode.REAL_SHEET

    val currentOverlay: OverlayScreen
        get() = overlayStack.lastOrNull() ?: OverlayScreen.None

    val activeBiltis: List<Bilti>
        get() = allBiltis.filter { it.haalat == RecordStatus.CHALU }

    val trashBiltis: List<Bilti>
        get() = allBiltis.filter { it.haalat == RecordStatus.KACHRA }

    val activeStocks: List<StockEntry>
        get() = allStocks.filter { it.haalat == RecordStatus.CHALU }

    val trashStocks: List<StockEntry>
        get() = allStocks.filter { it.haalat == RecordStatus.KACHRA }

    val trashKharchas: List<KharchaEntry>
        get() = allKharchas.filter { it.haalat == RecordStatus.KACHRA && !it.isFromStock }

    fun kharchaSummary(stockTagLabel: String = "[stock se]"): KharchaSummary {
        val filteredManual = allKharchas.filter { entry ->
            entry.haalat == RecordStatus.CHALU &&
                !entry.isFromStock &&
                matchesDate(entry.dinak, kharchaDateMode, kharchaCustomStart, kharchaCustomEnd, today) &&
                (kharchaFarmFilter == null || NameNormalizer.isSameName(entry.farm, kharchaFarmFilter))
        }
        val filteredBalances = stockBalances.map { bal ->
            val keepBal = kharchaFarmFilter == null || NameNormalizer.isSameName(bal.farmDisplay, kharchaFarmFilter)
            if (!keepBal) bal.copy(usedLots = emptyList())
            else bal.copy(
                usedLots = bal.usedLots.filter {
                    matchesDate(it.dinak, kharchaDateMode, kharchaCustomStart, kharchaCustomEnd, today)
                }
            )
        }
        return KharchaCalculator.summarize(
            manualEntries = filteredManual,
            stockBalances = filteredBalances,
            stockTagLabel = stockTagLabel,
        )
    }

    private fun matchesDate(
        dinak: LocalDate,
        mode: DateFilterMode,
        customStart: LocalDate?,
        customEnd: LocalDate?,
        today: LocalDate,
    ): Boolean = when (mode) {
        DateFilterMode.ALL -> true
        DateFilterMode.TODAY -> dinak == today
        DateFilterMode.THIS_MONTH -> YearMonth.from(dinak) == YearMonth.from(today)
        DateFilterMode.THIS_FY -> {
            val (start, end) = BiltiCalculator.financialYearBounds(today)
            !dinak.isBefore(start) && !dinak.isAfter(end)
        }
        DateFilterMode.CUSTOM -> {
            val start = customStart ?: LocalDate.MIN
            val end = customEnd ?: LocalDate.MAX
            !dinak.isBefore(start) && !dinak.isAfter(end)
        }
    }

    val homeFilteredBiltis: List<Bilti>
        get() = filterByDate(activeBiltis, homeDateMode, homeCustomStart, homeCustomEnd, today)

    val bikriFilteredBiltis: List<Bilti>
        get() {
            var list = filterByDate(
                activeBiltis,
                bikriFilter.dateFilterMode,
                bikriFilter.customStart,
                bikriFilter.customEnd,
                today,
            )
            if (bikriFilter.pendingAmountOnly) {
                list = list.filter { (summariesById[it.biltiId]?.pendingAmountLineCount ?: 0) > 0 }
            }
            if (bikriFilter.hasDueOnly) {
                list = list.filter { (summariesById[it.biltiId]?.baaki ?: BigDecimal.ZERO) > BigDecimal.ZERO }
            }
            if (bikriFilter.selectedParty != null) {
                val key = NameNormalizer.normalizeKey(bikriFilter.selectedParty)
                list = list.filter { NameNormalizer.normalizeKey(it.party) == key }
            }
            if (bikriFilter.selectedFarm != null) {
                val key = NameNormalizer.normalizeKey(bikriFilter.selectedFarm)
                list = list.filter { NameNormalizer.normalizeKey(it.farm) == key }
            }
            if (bikriFilter.selectedMaal != null) {
                val key = NameNormalizer.normalizeKey(bikriFilter.selectedMaal)
                list = list.filter { b ->
                    summariesById[b.biltiId]?.maalSummaries?.any { it.maalKey == key } == true
                }
            }
            val q = NameNormalizer.normalizeKey(bikriFilter.query)
            if (q.isNotEmpty()) {
                list = list.filter { b ->
                    NameNormalizer.normalizeKey(b.party).contains(q) ||
                        NameNormalizer.normalizeKey(b.farm).contains(q) ||
                        NameNormalizer.normalizeKey(b.biltiNo).contains(q) ||
                        NameNormalizer.normalizeKey(b.grahak).contains(q) ||
                        summariesById[b.biltiId]?.maalSummaries?.any { it.maalKey.contains(q) } == true
                }
            }
            return list
        }

    fun groupRows(tab: HisabTab, source: List<Bilti> = homeFilteredBiltis): List<GroupReportRow> =
        when (tab) {
            HisabTab.PARTY -> BiltiCalculator.reportByParty(source)
            HisabTab.FARM -> BiltiCalculator.reportByFarm(source)
            HisabTab.DAY -> BiltiCalculator.reportByDay(source)
            HisabTab.MONTH -> BiltiCalculator.reportByMonth(source)
            HisabTab.MAAL -> emptyList()
        }

    fun maalRows(source: List<Bilti> = homeFilteredBiltis): List<MaalSummary> =
        BiltiCalculator.reportByMaal(source)

    fun biltisForHisab(tab: HisabTab, key: String): List<Bilti> =
        homeFilteredBiltis.filter { b ->
            when (tab) {
                HisabTab.PARTY -> NameNormalizer.normalizeKey(b.party) == key
                HisabTab.FARM -> NameNormalizer.normalizeKey(b.farm) == key
                HisabTab.DAY -> b.dinak.toString() == key
                HisabTab.MONTH -> YearMonth.from(b.dinak).toString() == key
                HisabTab.MAAL -> summariesById[b.biltiId]?.maalSummaries?.any { it.maalKey == key } == true
            }
        }

    private fun filterByDate(
        list: List<Bilti>,
        mode: DateFilterMode,
        customStart: LocalDate?,
        customEnd: LocalDate?,
        today: LocalDate,
    ): List<Bilti> = when (mode) {
        DateFilterMode.ALL -> list
        DateFilterMode.TODAY -> list.filter { it.dinak == today }
        DateFilterMode.THIS_MONTH -> {
            val ym = YearMonth.from(today)
            list.filter { YearMonth.from(it.dinak) == ym }
        }
        DateFilterMode.THIS_FY -> {
            val (start, end) = BiltiCalculator.financialYearBounds(today)
            list.filter { !it.dinak.isBefore(start) && !it.dinak.isAfter(end) }
        }
        DateFilterMode.CUSTOM -> {
            val start = customStart ?: LocalDate.MIN
            val end = customEnd ?: LocalDate.MAX
            list.filter { !it.dinak.isBefore(start) && !it.dinak.isAfter(end) }
        }
    }
}

private data class NavState(
    val activeTab: MainTab = MainTab.HOME,
    val overlayStack: List<OverlayScreen> = emptyList(),
    val homeDateMode: DateFilterMode = DateFilterMode.THIS_MONTH,
    val homeCustomStart: LocalDate? = null,
    val homeCustomEnd: LocalDate? = null,
    val kharchaDateMode: DateFilterMode = DateFilterMode.THIS_MONTH,
    val kharchaCustomStart: LocalDate? = null,
    val kharchaCustomEnd: LocalDate? = null,
    val kharchaFarmFilter: String? = null,
    val showKharchaForm: Boolean = false,
    val editingKharcha: KharchaEntry? = null,
    val showStockForm: Boolean = false,
    val editingStock: StockEntry? = null,
    val bikriFilter: BikriFilterState = BikriFilterState(),
    val hisabTab: HisabTab = HisabTab.PARTY,
    val snackbarMessageRes: Int? = null,
)

class FarmerBookViewModel(application: Application) : AndroidViewModel(application) {

    val preferences = AppPreferences(application)
    private val sessionStore = SecureSessionStore(application)
    private val authManager = GoogleAuthManager(application)
    private val sheetService = GoogleSheetService()
    private val realRepo = RealSheetRepository(application)
    private val demoRepository = DemoRepository()
    private val navState = MutableStateFlow(NavState())
    private val realState = MutableStateFlow(
        RealSheetDataState(
            session = sessionStore.read(),
            isOnline = checkNetworkConnected(application),
        )
    )
    private var roomObserveJob: Job? = null
    private var observedSub: String = ""
    private val connectivityManager = application.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            realState.update { it.copy(isOnline = true) }
            val prefs = preferences.state.value
            val s = realState.value.session
            if (prefs.onboardingCompleted && !prefs.demoModeActive && s.isSignedIn && s.hasLinkedSheet && s.hasDriveToken) {
                syncNow(silent = true)
            }
        }

        override fun onLost(network: Network) {
            val online = checkNetworkConnected(getApplication())
            realState.update { it.copy(isOnline = online) }
        }
    }

    private val _driveConsentIntent = MutableSharedFlow<IntentSender>(extraBufferCapacity = 1)
    val driveConsentIntent: SharedFlow<IntentSender> = _driveConsentIntent.asSharedFlow()

    init {
        runCatching { connectivityManager?.registerDefaultNetworkCallback(networkCallback) }
        val prefs = preferences.state.value
        val savedSession = realState.value.session
        if (prefs.onboardingCompleted && !prefs.demoModeActive && savedSession.isSignedIn && savedSession.hasLinkedSheet) {
            // Immediately observe Room cache so offline cold-start works with zero loss
            startObservingAccount(savedSession.googleSub)
            realState.update { it.copy(flowState = RealSheetFlowState.Connected) }
            if (savedSession.hasDriveToken && realState.value.isOnline) {
                refreshRealSheet(silent = true)
            } else if (!savedSession.hasDriveToken && realState.value.isOnline) {
                realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
            }
        } else if (prefs.onboardingCompleted && !prefs.demoModeActive && !savedSession.isSignedIn) {
            // Inconsistent state (no account saved) — return cleanly to onboarding
            preferences.returnToOnboarding()
        }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
    }

    private fun startObservingAccount(ownerSub: String) {
        if (ownerSub.isBlank()) return
        if (observedSub == ownerSub && roomObserveJob?.isActive == true) return
        roomObserveJob?.cancel()
        observedSub = ownerSub
        roomObserveJob = viewModelScope.launch {
            realRepo.observeSnapshot(ownerSub).collect { snap ->
                val syncedParties = snap.suchi.filter { it.tarah == "PARTY" && it.active }.map { it.naam }
                val syncedFarms = snap.suchi.filter { it.tarah == "FARM" && it.active }.map { it.naam }
                val syncedMaals = snap.suchi.filter { it.tarah == "MAAL" && it.active }.map { it.naam }
                val mergedMaals = (syncedMaals + DefaultMasterLists.initialMaal)
                    .distinctBy { NameNormalizer.normalizeKey(it) }
                val syncedBhags = snap.suchi.filter { it.tarah == "BHAG" && it.active }.map { it.naam }
                val mergedBhags = (DefaultMasterLists.initialKharchaBhag + syncedBhags)
                    .distinctBy { NameNormalizer.normalizeKey(it) }
                val syncedVarieties = snap.suchi
                    .filter { it.tarah == "VARIETY" && it.active }
                    .groupBy({ it.parentMaal }, { it.naam })
                    .mapValues { (_, vals) -> vals.distinctBy { NameNormalizer.normalizeKey(it) } }
                val newBalances = StockFifoCalculator.calculateBalances(snap.stocks, snap.thresholdsByGroupKey)
                LowStockNotifier.notifyIfNeeded(
                    context = getApplication(),
                    enabledByUser = preferences.state.value.lowStockNotificationsEnabled,
                    balances = newBalances,
                )
                realState.update { cur ->
                    val currentActiveId = cur.activeConflictQueueId
                    val stillExists = currentActiveId != null && snap.conflictItems.any { it.queueId == currentActiveId }
                    cur.copy(
                        biltis = snap.biltis,
                        metaById = snap.metaById,
                        kharchas = snap.kharchas,
                        kharchaMetaById = snap.kharchaMetaById,
                        stocks = snap.stocks,
                        stockSyncStatusById = snap.stockSyncStatusById,
                        stockThresholdsByGroupKey = snap.thresholdsByGroupKey,
                        parties = syncedParties.distinctBy { NameNormalizer.normalizeKey(it) },
                        farms = syncedFarms.distinctBy { NameNormalizer.normalizeKey(it) },
                        maals = mergedMaals,
                        bhags = mergedBhags,
                        varietiesByMaal = syncedVarieties,
                        pendingDataCount = snap.pendingDataCount,
                        failedDataCount = snap.failedDataCount,
                        pendingPhotoCount = snap.pendingPhotoCount,
                        conflictItems = snap.conflictItems,
                        activeConflictQueueId = if (stillExists) currentActiveId else null,
                    )
                }
            }
        }
    }

    private fun stopObservingAccount() {
        roomObserveJob?.cancel()
        roomObserveJob = null
        observedSub = ""
    }

    private val demoPhase5Flow = combine(
        demoRepository.kharchas,
        demoRepository.stocks,
        demoRepository.thresholds,
        demoRepository.bhags,
    ) { kharchas, stocks, thresholds, bhags ->
        DemoPhase5State(kharchas, stocks, thresholds, bhags)
    }

    private data class DemoPhase5State(
        val kharchas: List<KharchaEntry>,
        val stocks: List<StockEntry>,
        val thresholds: Map<String, BigDecimal>,
        val bhags: List<String>,
    )

    private val coreInputsFlow = combine(
        preferences.state,
        navState,
        realState,
        demoRepository.biltis,
        demoRepository.parties,
    ) { prefs, nav, real, demoBiltis, demoParties ->
        CoreInputs(prefs, nav, real, demoBiltis, demoParties)
    }

    private data class CoreInputs(
        val prefs: UserPreferences,
        val nav: NavState,
        val real: RealSheetDataState,
        val demoBiltis: List<Bilti>,
        val demoParties: List<String>,
    )

    val uiState: StateFlow<FarmerBookUiState> = combine(
        coreInputsFlow,
        demoPhase5Flow,
    ) { core, demo5 ->
        val prefs = core.prefs
        val nav = core.nav
        val real = core.real
        val useReal = prefs.onboardingCompleted && !prefs.demoModeActive
        val mode = if (useReal) DataSourceMode.REAL_SHEET else DataSourceMode.DEMO

        val activeList = if (useReal) real.biltis else core.demoBiltis
        val activeKharchas = if (useReal) real.kharchas else demo5.kharchas
        val activeStocks = if (useReal) real.stocks else demo5.stocks
        val activeThresholds = if (useReal) real.stockThresholdsByGroupKey else demo5.thresholds
        val balances = StockFifoCalculator.calculateBalances(activeStocks, activeThresholds)
        val activeParties = if (useReal) real.parties else core.demoParties
        val activeFarms = if (useReal) real.farms else demoRepository.farms.value
        val activeMaals = if (useReal) real.maals else demoRepository.maals.value
        val activeBhags = if (useReal) real.bhags else demo5.bhags
        val activeVarieties = if (useReal) real.varietiesByMaal else demoRepository.varietiesByMaal.value
        val summaries = activeList.associate { it.biltiId to BiltiCalculator.summarizeBilti(it) }
        val today = LocalDate.now()
        val rawErrorsForJaanch = if (useReal) {
            real.rawNumberErrors.map { err ->
                err.recordId to "${err.tab} / ${err.column}: ${err.rawValue}"
            }
        } else emptyList()
        val jaanchIssues = JaanchEngine.audit(
            biltis = activeList,
            storedTotalsByBiltiId = if (useReal) real.storedTotalsByBiltiId else emptyMap(),
            stockEntries = activeStocks,
            rawSheetNumberErrors = rawErrorsForJaanch,
            today = today,
        )

        FarmerBookUiState(
            prefs = prefs,
            dataSourceMode = mode,
            realSheetFlowState = real.flowState,
            connectedSheetName = real.session.spreadsheetName,
            connectedSpreadsheetId = real.session.spreadsheetId,
            connectedAccountEmail = real.session.email,
            realRawNumberErrorCount = real.rawNumberErrors.size,
            isRefreshingSheet = real.isRefreshing,
            isBackingUpSheet = real.isBackingUp,
            showReadOnlyPhase3Dialog = real.showReadOnlyPhase3Dialog,
            activeTab = nav.activeTab,
            overlayStack = nav.overlayStack,
            homeDateMode = nav.homeDateMode,
            homeCustomStart = nav.homeCustomStart,
            homeCustomEnd = nav.homeCustomEnd,
            kharchaDateMode = nav.kharchaDateMode,
            kharchaCustomStart = nav.kharchaCustomStart,
            kharchaCustomEnd = nav.kharchaCustomEnd,
            kharchaFarmFilter = nav.kharchaFarmFilter,
            showKharchaForm = nav.showKharchaForm,
            editingKharcha = nav.editingKharcha,
            showStockForm = nav.showStockForm,
            editingStock = nav.editingStock,
            bikriFilter = nav.bikriFilter,
            hisabTab = nav.hisabTab,
            allBiltis = activeList,
            syncMetaById = if (useReal) real.metaById else emptyMap(),
            allKharchas = activeKharchas,
            kharchaMetaById = if (useReal) real.kharchaMetaById else emptyMap(),
            allStocks = activeStocks,
            stockSyncStatusById = if (useReal) real.stockSyncStatusById else emptyMap(),
            stockThresholdsByGroupKey = activeThresholds,
            stockBalances = balances,
            pendingDataCount = if (useReal) real.pendingDataCount else 0,
            failedDataCount = if (useReal) real.failedDataCount else 0,
            pendingPhotoCount = if (useReal) real.pendingPhotoCount else 0,
            conflictItems = if (useReal) real.conflictItems else emptyList(),
            activeConflict = if (useReal) real.activeConflictQueueId?.let { id -> real.conflictItems.firstOrNull { it.queueId == id } } else null,
            logoutWarningPendingCount = real.logoutWarningPendingCount,
            accountDeleteStep = real.accountDeleteStep,
            isSyncing = if (useReal) real.isSyncing else false,
            isOnline = real.isOnline,
            parties = activeParties,
            farms = activeFarms,
            maals = activeMaals,
            bhags = activeBhags,
            varietiesByMaal = activeVarieties,
            summariesById = summaries,
            jaanchIssues = jaanchIssues,
            snackbarMessageRes = nav.snackbarMessageRes,
            today = today,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FarmerBookUiState(
            prefs = preferences.state.value,
            dataSourceMode = if (preferences.state.value.onboardingCompleted && !preferences.state.value.demoModeActive) {
                DataSourceMode.REAL_SHEET
            } else {
                DataSourceMode.DEMO
            },
            realSheetFlowState = realState.value.flowState,
            connectedSheetName = realState.value.session.spreadsheetName,
            connectedAccountEmail = realState.value.session.email,
            allBiltis = if (preferences.state.value.onboardingCompleted && !preferences.state.value.demoModeActive) {
                emptyList()
            } else {
                demoRepository.biltis.value
            },
            parties = if (preferences.state.value.onboardingCompleted && !preferences.state.value.demoModeActive) {
                emptyList()
            } else {
                demoRepository.parties.value
            },
            farms = if (preferences.state.value.onboardingCompleted && !preferences.state.value.demoModeActive) {
                emptyList()
            } else {
                demoRepository.farms.value
            },
            maals = if (preferences.state.value.onboardingCompleted && !preferences.state.value.demoModeActive) {
                DefaultMasterLists.initialMaal
            } else {
                demoRepository.maals.value
            },
            varietiesByMaal = if (preferences.state.value.onboardingCompleted && !preferences.state.value.demoModeActive) {
                emptyMap()
            } else {
                demoRepository.varietiesByMaal.value
            },
            summariesById = if (preferences.state.value.onboardingCompleted && !preferences.state.value.demoModeActive) {
                emptyMap()
            } else {
                demoRepository.biltis.value.associate { it.biltiId to BiltiCalculator.summarizeBilti(it) }
            },
        ),
    )

    // Preferences
    fun setLanguage(language: AppLanguage) = preferences.setLanguage(language)
    fun setThemeMode(mode: AppThemeMode) = preferences.setThemeMode(mode)
    fun setWifiOnlyPhoto(enabled: Boolean) = preferences.setWifiOnlyPhotoUpload(enabled)

    fun setLowStockNotificationsEnabled(enabled: Boolean) {
        preferences.setLowStockNotificationsEnabled(enabled)
        if (enabled) {
            LowStockNotifier.notifyIfNeeded(
                context = getApplication(),
                enabledByUser = true,
                balances = uiState.value.stockBalances,
            )
        }
    }

    fun onNotificationPermissionDenied() {
        preferences.setLowStockNotificationsEnabled(false)
        navState.update { it.copy(snackbarMessageRes = R.string.notif_permission_denied) }
    }

    fun setBusinessName(name: String) {
        preferences.setBusinessName(name)
        navState.update { it.copy(snackbarMessageRes = R.string.settings_business_saved) }
    }

    fun updateBusinessLogo(uri: Uri) {
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val app = getApplication<Application>()
                    val dir = File(app.filesDir, "branding").apply { mkdirs() }
                    val target = File(dir, "business_logo.jpg")
                    val compressed = PhotoProcessor.compressToPrivateStorage(app, uri, "branding_logo")
                    if (compressed != null && compressed.exists()) {
                        compressed.copyTo(target, overwrite = true)
                        compressed.delete()
                        target.absolutePath
                    } else null
                }.getOrNull()
            }
            if (savedPath != null) {
                preferences.setBusinessLogoPath(savedPath)
                navState.update { it.copy(snackbarMessageRes = R.string.settings_logo_updated) }
            }
        }
    }

    fun removeBusinessLogo() {
        val currentPath = preferences.state.value.businessLogoPath
        if (currentPath.isNotBlank()) {
            runCatching { File(currentPath).delete() }
        }
        preferences.setBusinessLogoPath("")
        navState.update { it.copy(snackbarMessageRes = R.string.settings_logo_updated) }
    }

    fun createBackupCopy() {
        val session = realState.value.session
        if (!uiState.value.isRealSheetMode || !session.hasLinkedSheet) {
            navState.update { it.copy(snackbarMessageRes = R.string.settings_backup_demo_note) }
            return
        }
        if (!session.hasDriveToken) {
            realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
            return
        }
        viewModelScope.launch {
            realState.update { it.copy(isBackingUp = true) }
            val dateStamp = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
            val baseName = session.spreadsheetName.ifBlank { "FarmerBook Hisaab" }
            val backupName = "$baseName - Backup $dateStamp"
            when (val res = sheetService.copySpreadsheetBackup(session.accessToken, session.spreadsheetId, backupName)) {
                is SheetBackupResult.Success -> {
                    realState.update { it.copy(isBackingUp = false) }
                    navState.update { it.copy(snackbarMessageRes = R.string.settings_backup_success) }
                }
                SheetBackupResult.TokenExpired -> {
                    realState.update { it.copy(isBackingUp = false, flowState = RealSheetFlowState.TokenExpired) }
                }
                else -> {
                    realState.update { it.copy(isBackingUp = false) }
                    navState.update { it.copy(snackbarMessageRes = R.string.settings_backup_failed) }
                }
            }
        }
    }

    fun fixJaanchIssue(issue: JaanchIssue) {
        when (issue.type) {
            JaanchIssueType.STOCK_MINUS -> {
                navState.update { it.copy(activeTab = MainTab.STOCK, overlayStack = emptyList()) }
            }
            else -> {
                val biltiExists = uiState.value.allBiltis.any { it.biltiId == issue.recordId }
                if (biltiExists) {
                    pushOverlay(OverlayScreen.BiltiDetail(issue.recordId))
                } else {
                    navState.update { it.copy(activeTab = MainTab.BIKRI, overlayStack = emptyList()) }
                }
            }
        }
    }

    fun exportAndSharePdf(context: Context, spec: PdfReportSpec, printInstead: Boolean = false) {
        viewModelScope.launch {
            val labels = FarmerBookPdfGenerator.localizedLabels(context, preferences.state.value.language)
            val result = runCatching {
                FarmerBookPdfGenerator.generatePdfFile(context, spec, labels)
            }.getOrNull()
            if (result == null) {
                navState.update { it.copy(snackbarMessageRes = R.string.pdf_error) }
                return@launch
            }
            runCatching {
                if (printInstead) {
                    PdfShareHelper.printPdf(context, result.file, spec.reportTitle)
                } else {
                    PdfShareHelper.sharePdf(context, result.file, context.getString(R.string.pdf_chooser_title))
                }
            }.onFailure {
                navState.update { it.copy(snackbarMessageRes = R.string.pdf_error) }
            }
        }
    }

    fun startDemo() {
        // Never leak real-sheet Room or in-memory state into demo mode
        stopObservingAccount()
        navState.update { NavState() }
        realState.update {
            it.copy(
                flowState = RealSheetFlowState.Idle,
                showReadOnlyPhase3Dialog = false,
                logoutWarningPendingCount = null,
                activeConflictQueueId = null,
            )
        }
        preferences.startDemoMode()
    }

    fun saveDraft(json: String?) {
        // Keep Demo drafts strictly separate from Real Sheet mode
        if (preferences.state.value.demoModeActive) {
            preferences.saveDraftJson(json)
        }
    }

    fun readDraft(): String? =
        if (preferences.state.value.demoModeActive) preferences.readDraftJson() else null

    // ===== Phase 3: Google Sign-In, Drive Permission & Read-Only Sheet Flow =====

    fun startGoogleSignIn(activity: Activity) {
        if (!authManager.isWebClientIdConfigured()) {
            realState.update { it.copy(flowState = RealSheetFlowState.MissingClientId) }
            return
        }
        viewModelScope.launch {
            realState.update { it.copy(flowState = RealSheetFlowState.SigningIn) }
            when (val result = authManager.signInWithGoogle(activity)) {
                AuthSignInResult.MissingWebClientId -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.MissingClientId) }
                }
                AuthSignInResult.Cancelled -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.Idle) }
                }
                is AuthSignInResult.Failed -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.AuthFailed(result.code, result.detail)) }
                }
                is AuthSignInResult.Success -> {
                    val prev = realState.value.session
                    // Account switch guard: wipe ALL previous user data (session + Room cache + queued items)
                    val nextSession = if (prev.googleSub.isNotBlank() && prev.googleSub != result.identity.googleSub) {
                        stopObservingAccount()
                        realRepo.wipeAccount(prev.googleSub)
                        sessionStore.clearAll()
                        navState.update { NavState() }
                        GoogleSessionData(
                            googleSub = result.identity.googleSub,
                            email = result.identity.email,
                            displayName = result.identity.displayName,
                        )
                    } else {
                        prev.copy(
                            googleSub = result.identity.googleSub,
                            email = result.identity.email,
                            displayName = result.identity.displayName,
                        )
                    }
                    sessionStore.write(nextSession)
                    // Always show the 1-line Drive explainer BEFORE requesting Drive access
                    realState.value = RealSheetDataState(
                        flowState = RealSheetFlowState.NeedsDriveExplainer,
                        session = nextSession,
                        isOnline = checkNetworkConnected(getApplication()),
                    )
                }
            }
        }
    }

    fun requestDrivePermission(activity: Activity) {
        viewModelScope.launch {
            when (val outcome = authManager.requestDriveAccessToken(activity)) {
                is DriveAuthorizationOutcome.Granted -> {
                    saveAccessTokenAndProceed(outcome.accessToken)
                }
                is DriveAuthorizationOutcome.NeedsConsent -> {
                    _driveConsentIntent.tryEmit(outcome.intentSender)
                }
                is DriveAuthorizationOutcome.Failed -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.DriveDenied(outcome.code, outcome.detail)) }
                }
            }
        }
    }

    fun onDriveConsentIntentResult(data: Intent?) {
        when (val outcome = authManager.parseAuthorizationActivityResult(data)) {
            is DriveAuthorizationOutcome.Granted -> saveAccessTokenAndProceed(outcome.accessToken)
            is DriveAuthorizationOutcome.Failed -> {
                realState.update { it.copy(flowState = RealSheetFlowState.DriveDenied(outcome.code, outcome.detail)) }
            }
            is DriveAuthorizationOutcome.NeedsConsent -> {
                _driveConsentIntent.tryEmit(outcome.intentSender)
            }
        }
    }

    fun onDriveConsentCancelled() {
        realState.update { it.copy(flowState = RealSheetFlowState.DriveDenied("CONSENT_CANCELLED")) }
    }

    private fun saveAccessTokenAndProceed(token: String) {
        val updated = realState.value.session.copy(accessToken = token)
        sessionStore.write(updated)
        realState.update { it.copy(session = updated) }
        if (updated.hasLinkedSheet) {
            loadExistingSheet(updated.spreadsheetId, updated.spreadsheetName, token)
        } else {
            discoverAndLoadSheet()
        }
    }

    fun discoverAndLoadSheet() {
        val token = realState.value.session.accessToken
        if (token.isBlank()) {
            realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
            return
        }
        viewModelScope.launch {
            realState.update { it.copy(flowState = RealSheetFlowState.SearchingSheets) }
            when (val res = sheetService.discoverSheets(token)) {
                is DriveDiscoveryResult.SingleActive -> {
                    linkAndReadSheet(res.sheet, token)
                }
                is DriveDiscoveryResult.MultipleActive -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.PickSheet(res.sheets)) }
                }
                is DriveDiscoveryResult.OnlyTrashed -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.TrashedSheet(res.sheet)) }
                }
                DriveDiscoveryResult.NoneFound -> {
                    val defaultBiz = realState.value.session.displayName.ifBlank { "FarmerBook" }
                    realState.update {
                        it.copy(flowState = RealSheetFlowState.NeedsBusinessName(suggestedName = defaultBiz))
                    }
                }
                DriveDiscoveryResult.TokenExpired -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
                }
                DriveDiscoveryResult.PermissionDenied -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.DriveDenied("HTTP_403_FORBIDDEN")) }
                }
                DriveDiscoveryResult.NetworkError -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.ErrorNetwork) }
                }
            }
        }
    }

    fun pickExistingSheet(sheet: DriveSheetCandidate) {
        val token = realState.value.session.accessToken
        if (token.isBlank()) {
            realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
            return
        }
        linkAndReadSheet(sheet, token)
    }

    private fun linkAndReadSheet(sheet: DriveSheetCandidate, token: String) {
        val updated = realState.value.session.copy(
            spreadsheetId = sheet.fileId,
            spreadsheetName = sheet.name,
            pendingSetupId = "",
        )
        sessionStore.write(updated)
        realState.update { it.copy(session = updated) }
        loadExistingSheet(sheet.fileId, sheet.name, token)
    }

    fun createNewSheet(businessName: String, allowCreateWhenTrashed: Boolean = false) {
        val currentSession = realState.value.session
        val token = currentSession.accessToken
        if (token.isBlank()) {
            realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
            return
        }
        // Persist a stable setupId before calling Drive so retries after network drop never duplicate
        val setupId = currentSession.pendingSetupId.ifBlank { UUID.randomUUID().toString() }
        val sessionWithSetup = currentSession.copy(pendingSetupId = setupId)
        sessionStore.write(sessionWithSetup)
        realState.update { it.copy(session = sessionWithSetup, flowState = RealSheetFlowState.CreatingSheet) }

        viewModelScope.launch {
            when (
                val res = sheetService.createSheetAndFolders(
                    accessToken = token,
                    businessName = businessName,
                    setupId = setupId,
                    allowCreateWhenTrashed = allowCreateWhenTrashed,
                )
            ) {
                is SheetCreateResult.Success -> {
                    val linked = realState.value.session.copy(
                        spreadsheetId = res.setup.spreadsheetId,
                        spreadsheetName = res.setup.spreadsheetName,
                        photoFolderId = res.setup.photoFolderId,
                        biltiFolderId = res.setup.biltiFolderId,
                        billFolderId = res.setup.billFolderId,
                        pendingSetupId = "",
                    )
                    sessionStore.write(linked)
                    realState.update { it.copy(session = linked) }
                    loadExistingSheet(linked.spreadsheetId, linked.spreadsheetName, token)
                }
                is SheetCreateResult.MultipleSheetsFound -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.PickSheet(res.sheets)) }
                }
                is SheetCreateResult.TrashedSheetExists -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.TrashedSheet(res.sheet)) }
                }
                SheetCreateResult.AlreadyInProgress -> {
                    navState.update { it.copy(snackbarMessageRes = R.string.sheet_error_duplicate_guard) }
                }
                SheetCreateResult.TokenExpired -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
                }
                SheetCreateResult.PermissionDenied -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.DriveDenied("HTTP_403_FORBIDDEN")) }
                }
                SheetCreateResult.NetworkError -> {
                    val biz = businessName.ifBlank { "FarmerBook" }
                    realState.update {
                        it.copy(
                            flowState = RealSheetFlowState.NeedsBusinessName(
                                suggestedName = biz,
                                allowCreateWhenTrashed = allowCreateWhenTrashed,
                            ),
                        )
                    }
                    navState.update { it.copy(snackbarMessageRes = R.string.sheet_error_network) }
                }
            }
        }
    }

    fun refreshRealSheet(silent: Boolean = false) {
        val s = realState.value.session
        if (!s.hasLinkedSheet) {
            discoverAndLoadSheet()
            return
        }
        if (!s.hasDriveToken) {
            realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
            return
        }
        loadExistingSheet(s.spreadsheetId, s.spreadsheetName, s.accessToken, silentRefresh = silent)
    }

    private fun loadExistingSheet(
        spreadsheetId: String,
        fallbackName: String,
        token: String,
        silentRefresh: Boolean = false,
    ) {
        viewModelScope.launch {
            realState.update {
                if (silentRefresh) it.copy(isRefreshing = true)
                else it.copy(flowState = RealSheetFlowState.ReadingSheet, isRefreshing = true)
            }
            when (val res = sheetService.readAllTabs(token, spreadsheetId)) {
                is SheetReadResult.Success -> {
                    val resolvedName = res.sheetName.ifBlank { fallbackName }
                    val updatedSession = realState.value.session.copy(spreadsheetName = resolvedName)
                    sessionStore.write(updatedSession)
                    // Cache remote snapshot into Room while preserving any unsent local pending items
                    if (updatedSession.googleSub.isNotBlank()) {
                        realRepo.cacheRemoteSnapshot(updatedSession.googleSub, res.data)
                        startObservingAccount(updatedSession.googleSub)
                    }
                    realState.update {
                        it.copy(
                            flowState = RealSheetFlowState.Connected,
                            session = updatedSession,
                            rawNumberErrors = res.data.rawNumberErrors,
                            storedTotalsByBiltiId = res.data.storedTotalsByBiltiId,
                            isRefreshing = false,
                            isOnline = true,
                        )
                    }
                    preferences.startRealSheetMode()
                    if (silentRefresh) {
                        navState.update { it.copy(snackbarMessageRes = R.string.sheet_refresh_done) }
                    } else {
                        navState.value = NavState()
                    }
                    if (updatedSession.googleSub.isNotBlank() && realRepo.countPendingItems(updatedSession.googleSub) > 0) {
                        syncNow(silent = true)
                    }
                }
                is SheetReadResult.Trashed -> {
                    realState.update {
                        it.copy(
                            flowState = RealSheetFlowState.TrashedSheet(
                                DriveSheetCandidate(fileId = spreadsheetId, name = res.sheetName, trashed = true),
                            ),
                            isRefreshing = false,
                        )
                    }
                }
                SheetReadResult.MissingOrDeleted -> {
                    val cleared = realState.value.session.copy(spreadsheetId = "", spreadsheetName = "")
                    sessionStore.write(cleared)
                    realState.update {
                        it.copy(
                            session = cleared,
                            biltis = emptyList(),
                            parties = emptyList(),
                            farms = emptyList(),
                            varietiesByMaal = emptyMap(),
                            rawNumberErrors = emptyList(),
                            storedTotalsByBiltiId = emptyMap(),
                            flowState = RealSheetFlowState.MissingOrRevoked,
                            isRefreshing = false,
                        )
                    }
                }
                SheetReadResult.TokenExpired -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired, isRefreshing = false) }
                }
                SheetReadResult.PermissionDenied -> {
                    realState.update { it.copy(flowState = RealSheetFlowState.MissingOrRevoked, isRefreshing = false) }
                }
                SheetReadResult.BackupFileNotAllowed -> {
                    val cleared = realState.value.session.copy(spreadsheetId = "", spreadsheetName = "")
                    sessionStore.write(cleared)
                    realState.update {
                        it.copy(
                            session = cleared,
                            biltis = emptyList(),
                            parties = emptyList(),
                            farms = emptyList(),
                            varietiesByMaal = emptyMap(),
                            rawNumberErrors = emptyList(),
                            storedTotalsByBiltiId = emptyMap(),
                            flowState = RealSheetFlowState.MissingOrRevoked,
                            isRefreshing = false,
                        )
                    }
                    navState.update { it.copy(snackbarMessageRes = R.string.sheet_backup_not_allowed) }
                }
                SheetReadResult.NetworkError -> {
                    val alreadyConnected = preferences.state.value.onboardingCompleted && !preferences.state.value.demoModeActive
                    realState.update {
                        it.copy(
                            flowState = if (alreadyConnected) RealSheetFlowState.Connected else RealSheetFlowState.ErrorNetwork,
                            isRefreshing = false,
                            isOnline = false,
                        )
                    }
                }
            }
        }
    }

    fun dismissGoogleSetupDialog() {
        realState.update { it.copy(flowState = RealSheetFlowState.Idle) }
    }

    fun dismissReadOnlyPhase3Dialog() {
        realState.update { it.copy(showReadOnlyPhase3Dialog = false) }
    }

    fun showReadOnlyNotice() {
        realState.update { it.copy(showReadOnlyPhase3Dialog = true) }
    }

    fun requestLogout() {
        val ownerSub = realState.value.session.googleSub
        if (ownerSub.isBlank()) {
            confirmLogout()
            return
        }
        viewModelScope.launch {
            val pending = realRepo.countPendingItems(ownerSub)
            if (pending > 0) {
                realState.update { it.copy(logoutWarningPendingCount = pending) }
            } else {
                confirmLogout()
            }
        }
    }

    fun dismissLogoutWarning() {
        realState.update { it.copy(logoutWarningPendingCount = null) }
    }

    fun confirmLogout() {
        val ownerSub = realState.value.session.googleSub
        viewModelScope.launch {
            stopObservingAccount()
            realRepo.wipeAccount(ownerSub)
            sessionStore.clearAll()
            authManager.clearCredentialState()
            realState.value = RealSheetDataState(isOnline = checkNetworkConnected(getApplication()))
            navState.value = NavState()
            preferences.returnToOnboarding()
        }
    }

    fun logout() = confirmLogout()

    // Phase 7: Two-step Account Delete (Step 1 warns about pending queue & confirms local wipe; Step 2 asks Drive choice with Keep as DEFAULT)
    fun requestAccountDelete() {
        val ownerSub = realState.value.session.googleSub
        viewModelScope.launch {
            val pending = if (ownerSub.isNotBlank()) realRepo.countPendingItems(ownerSub) else 0
            realState.update { it.copy(accountDeleteStep = AccountDeleteStep.ConfirmLocalWipe(pending)) }
        }
    }

    fun dismissAccountDelete() {
        realState.update { it.copy(accountDeleteStep = AccountDeleteStep.None) }
    }

    fun proceedAccountDeleteToDriveChoice() {
        val s = realState.value.session
        val hasDriveTarget = s.hasDriveToken && (
            s.spreadsheetId.isNotBlank() ||
                s.photoFolderId.isNotBlank() ||
                s.biltiFolderId.isNotBlank() ||
                s.billFolderId.isNotBlank()
            )
        if (hasDriveTarget) {
            realState.update { it.copy(accountDeleteStep = AccountDeleteStep.ChooseDriveAction) }
        } else {
            executeAccountDelete(trashDriveFiles = false)
        }
    }

    fun executeAccountDelete(trashDriveFiles: Boolean = false) {
        val snapshot = realState.value.session
        viewModelScope.launch {
            realState.update { it.copy(accountDeleteStep = AccountDeleteStep.InProgress) }

            var trashHadPartialFailure = false
            var attemptedTrash = false
            if (trashDriveFiles && snapshot.hasDriveToken) {
                val ids = listOf(
                    snapshot.spreadsheetId,
                    snapshot.biltiFolderId,
                    snapshot.billFolderId,
                    snapshot.photoFolderId,
                ).filter { it.isNotBlank() }.distinct()
                if (ids.isNotEmpty()) {
                    attemptedTrash = true
                    for (id in ids) {
                        val ok = sheetService.trashDriveFile(snapshot.accessToken, id)
                        if (!ok) trashHadPartialFailure = true
                    }
                }
            }

            stopObservingAccount()
            `in`.farmerbook.app.data.sync.FarmerBookSyncWorker.cancelAll(getApplication())
            realRepo.wipeAllLocalDataForAccountDelete(snapshot.googleSub)
            sessionStore.clearAll()
            authManager.clearCredentialState()
            preferences.clearAllForAccountDelete()
            demoRepository.resetDemo()

            val resultRes = when {
                !attemptedTrash -> R.string.account_delete_done_kept
                trashHadPartialFailure -> R.string.account_delete_done_trash_partial
                else -> R.string.account_delete_done_trashed
            }
            realState.value = RealSheetDataState(isOnline = checkNetworkConnected(getApplication()))
            navState.value = NavState(snackbarMessageRes = resultRes)
        }
    }

    // Navigation
    fun selectTab(tab: MainTab) {
        navState.update { it.copy(activeTab = tab, overlayStack = emptyList()) }
    }

    fun pushOverlay(screen: OverlayScreen) {
        navState.update { it.copy(overlayStack = it.overlayStack + screen) }
    }

    fun popOverlay() {
        navState.update {
            if (it.overlayStack.isNotEmpty()) it.copy(overlayStack = it.overlayStack.dropLast(1))
            else it
        }
    }

    fun replaceTopOverlay(screen: OverlayScreen) {
        navState.update {
            val next = if (it.overlayStack.isEmpty()) listOf(screen) else it.overlayStack.dropLast(1) + screen
            it.copy(overlayStack = next)
        }
    }

    fun clearSnackbar() = navState.update { it.copy(snackbarMessageRes = null) }

    // Filters
    fun setHomeDateMode(mode: DateFilterMode, start: LocalDate? = null, end: LocalDate? = null) {
        navState.update {
            it.copy(
                homeDateMode = mode,
                homeCustomStart = start ?: it.homeCustomStart,
                homeCustomEnd = end ?: it.homeCustomEnd,
            )
        }
    }

    fun updateBikriFilter(transform: (BikriFilterState) -> BikriFilterState) {
        navState.update { it.copy(bikriFilter = transform(it.bikriFilter)) }
    }

    fun jumpToBikriPendingAmounts() {
        navState.update {
            it.copy(
                activeTab = MainTab.BIKRI,
                overlayStack = emptyList(),
                bikriFilter = BikriFilterState(pendingAmountOnly = true),
            )
        }
    }

    fun jumpToBikriForHisab(tab: HisabTab, key: String, label: String) {
        val current = navState.value
        val filter = when (tab) {
            HisabTab.PARTY -> BikriFilterState(selectedParty = label, dateFilterMode = current.homeDateMode, customStart = current.homeCustomStart, customEnd = current.homeCustomEnd)
            HisabTab.FARM -> BikriFilterState(selectedFarm = label, dateFilterMode = current.homeDateMode, customStart = current.homeCustomStart, customEnd = current.homeCustomEnd)
            HisabTab.MAAL -> BikriFilterState(selectedMaal = label, dateFilterMode = current.homeDateMode, customStart = current.homeCustomStart, customEnd = current.homeCustomEnd)
            HisabTab.DAY -> {
                val d = LocalDate.parse(key)
                BikriFilterState(dateFilterMode = DateFilterMode.CUSTOM, customStart = d, customEnd = d)
            }
            HisabTab.MONTH -> {
                val ym = YearMonth.parse(key)
                BikriFilterState(dateFilterMode = DateFilterMode.CUSTOM, customStart = ym.atDay(1), customEnd = ym.atEndOfMonth())
            }
        }
        navState.update { it.copy(activeTab = MainTab.BIKRI, overlayStack = emptyList(), bikriFilter = filter) }
    }

    fun selectHisabTab(tab: HisabTab) {
        navState.update { it.copy(hisabTab = tab) }
    }

    // ===== CRUD: Demo stays strictly in memory; Real Sheet mode is offline-first via Room + WorkManager + atomic batchUpdate =====

    fun saveBilti(bilti: Bilti, messageRes: Int) {
        saveBiltiWithPhoto(bilti, null, messageRes)
    }

    fun saveBiltiWithPhoto(bilti: Bilti, photoUri: Uri?, demoMessageRes: Int = R.string.form_saved_demo) {
        if (preferences.state.value.demoModeActive) {
            demoRepository.upsertBilti(bilti)
            preferences.saveDraftJson(null)
            navState.update {
                it.copy(
                    overlayStack = it.overlayStack.dropLast(1),
                    snackbarMessageRes = demoMessageRes,
                )
            }
            return
        }

        val session = realState.value.session
        if (session.googleSub.isBlank()) return
        val existing = realState.value.biltis.firstOrNull { it.biltiId == bilti.biltiId }
        val wifiOnly = preferences.state.value.wifiOnlyPhotoUpload

        viewModelScope.launch {
            var photoCompressFailed = false
            val compressedFile = if (photoUri != null) {
                val f = PhotoProcessor.compressToPrivateStorage(getApplication(), photoUri, bilti.biltiId)
                if (f == null) photoCompressFailed = true
                f
            } else {
                null
            }

            realRepo.enqueueCreateOrEdit(
                ownerSub = session.googleSub,
                bilti = bilti,
                existingBilti = existing,
                compressedPhotoFile = compressedFile,
                wifiOnlyPhoto = wifiOnly,
            )

            navState.update {
                it.copy(
                    overlayStack = it.overlayStack.dropLast(1),
                    snackbarMessageRes = if (photoCompressFailed) R.string.photo_compress_failed else R.string.form_saved_queued,
                )
            }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun moveToTrash(biltiId: String, messageRes: Int) {
        if (preferences.state.value.demoModeActive) {
            demoRepository.moveToTrash(biltiId)
            navState.update {
                it.copy(overlayStack = emptyList(), snackbarMessageRes = messageRes)
            }
            return
        }
        val session = realState.value.session
        val existing = realState.value.biltis.firstOrNull { it.biltiId == biltiId } ?: return
        if (session.googleSub.isBlank()) return
        viewModelScope.launch {
            realRepo.enqueueStatusChange(session.googleSub, existing, RecordStatus.KACHRA)
            navState.update {
                it.copy(overlayStack = emptyList(), snackbarMessageRes = R.string.detail_trashed_queued)
            }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun restoreFromTrash(biltiId: String, messageRes: Int) {
        if (preferences.state.value.demoModeActive) {
            demoRepository.restoreFromTrash(biltiId)
            navState.update { it.copy(snackbarMessageRes = messageRes) }
            return
        }
        val session = realState.value.session
        val existing = realState.value.biltis.firstOrNull { it.biltiId == biltiId } ?: return
        if (session.googleSub.isBlank()) return
        viewModelScope.launch {
            realRepo.enqueueStatusChange(session.googleSub, existing, RecordStatus.CHALU)
            navState.update { it.copy(snackbarMessageRes = R.string.trash_restored) }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun updateLineAmounts(biltiId: String, amounts: Map<String, Pair<BigDecimal?, BigDecimal?>>, messageRes: Int) {
        if (preferences.state.value.demoModeActive) {
            demoRepository.updateLineAmounts(biltiId, amounts)
            navState.update { it.copy(snackbarMessageRes = messageRes) }
            return
        }
        val session = realState.value.session
        val existing = realState.value.biltis.firstOrNull { it.biltiId == biltiId } ?: return
        if (session.googleSub.isBlank()) return
        viewModelScope.launch {
            realRepo.enqueueFillAmounts(session.googleSub, existing, amounts)
            navState.update { it.copy(snackbarMessageRes = R.string.form_saved_queued) }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun attachPhotoToBilti(biltiId: String, photoUri: Uri) {
        if (preferences.state.value.demoModeActive) return
        val session = realState.value.session
        if (session.googleSub.isBlank()) return
        val wifiOnly = preferences.state.value.wifiOnlyPhotoUpload
        viewModelScope.launch {
            val file = PhotoProcessor.compressToPrivateStorage(getApplication(), photoUri, biltiId)
            if (file == null) {
                navState.update { it.copy(snackbarMessageRes = R.string.photo_compress_failed) }
                return@launch
            }
            realRepo.enqueuePhotoOnly(session.googleSub, biltiId, file, wifiOnly)
            navState.update { it.copy(snackbarMessageRes = R.string.photo_status_pending) }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun syncNow(silent: Boolean = false) {
        if (preferences.state.value.demoModeActive) return
        val session = realState.value.session
        if (!session.isSignedIn || !session.hasLinkedSheet) return
        if (!session.hasDriveToken) {
            if (!silent) {
                realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
                navState.update { it.copy(snackbarMessageRes = R.string.sync_need_auth) }
            }
            return
        }
        val wifiOnly = preferences.state.value.wifiOnlyPhotoUpload
        viewModelScope.launch {
            if (!silent) {
                realRepo.retryFailedAndSyncNow(session.googleSub, wifiOnly)
            }
            realState.update { it.copy(isSyncing = true, isOnline = checkNetworkConnected(getApplication())) }
            val dataRes = realRepo.syncEngine.runDataSync(
                ownerSub = session.googleSub,
                accessToken = session.accessToken,
                spreadsheetId = session.spreadsheetId,
            )
            when (dataRes) {
                SyncRunResult.TokenExpired -> {
                    realState.update { it.copy(isSyncing = false, flowState = RealSheetFlowState.TokenExpired) }
                    return@launch
                }
                SyncRunResult.MissingOrRevoked -> {
                    realState.update { it.copy(isSyncing = false, flowState = RealSheetFlowState.MissingOrRevoked) }
                    return@launch
                }
                else -> Unit
            }

            val allowPhotoNow = !wifiOnly || isOnWifi(getApplication())
            val photoRes = if (allowPhotoNow) {
                realRepo.syncEngine.runPhotoSync(
                    ownerSub = session.googleSub,
                    accessToken = session.accessToken,
                    spreadsheetId = session.spreadsheetId,
                    biltiFolderId = session.biltiFolderId,
                    billFolderId = session.billFolderId,
                )
            } else {
                SyncRunResult.Completed(0, 0, 0, 0)
            }
            realState.update { it.copy(isSyncing = false) }
            if (photoRes == SyncRunResult.TokenExpired) {
                realState.update { it.copy(flowState = RealSheetFlowState.TokenExpired) }
                return@launch
            }
            if (!silent && dataRes is SyncRunResult.Completed) {
                val pFailed = (photoRes as? SyncRunResult.Completed)?.failed ?: 0
                if (dataRes.conflicts == 0 && dataRes.failed == 0 && pFailed == 0) {
                    navState.update { it.copy(snackbarMessageRes = R.string.sync_done_all) }
                }
            }
        }
    }

    fun openFirstConflict() {
        val first = realState.value.conflictItems.firstOrNull() ?: return
        realState.update { it.copy(activeConflictQueueId = first.queueId) }
    }

    fun openConflictForBilti(biltiId: String) {
        val item = realState.value.conflictItems.firstOrNull { it.entityId == biltiId } ?: return
        realState.update { it.copy(activeConflictQueueId = item.queueId) }
    }

    fun dismissConflictDialog() {
        realState.update { it.copy(activeConflictQueueId = null) }
    }

    fun resolveConflictKeepLocal(queueId: String) {
        val sub = realState.value.session.googleSub
        if (sub.isBlank()) return
        viewModelScope.launch {
            realRepo.resolveConflictKeepLocal(sub, queueId)
            realState.update { it.copy(activeConflictQueueId = null) }
            navState.update { it.copy(snackbarMessageRes = R.string.conflict_resolved_local) }
            if (checkNetworkConnected(getApplication()) && realState.value.session.hasDriveToken) {
                syncNow(silent = true)
            }
        }
    }

    fun resolveConflictKeepSheet(queueId: String) {
        val sub = realState.value.session.googleSub
        if (sub.isBlank()) return
        viewModelScope.launch {
            realRepo.resolveConflictKeepSheet(sub, queueId)
            realState.update { it.copy(activeConflictQueueId = null) }
            navState.update { it.copy(snackbarMessageRes = R.string.conflict_resolved_remote) }
        }
    }

    // ===== Phase 5: Kharcha & Stock CRUD (Demo isolated in memory; Real Sheet offline-first via Room queue) =====

    fun setKharchaDateMode(mode: DateFilterMode, start: LocalDate? = null, end: LocalDate? = null) {
        navState.update {
            it.copy(
                kharchaDateMode = mode,
                kharchaCustomStart = start ?: it.kharchaCustomStart,
                kharchaCustomEnd = end ?: it.kharchaCustomEnd,
            )
        }
    }

    fun setKharchaFarmFilter(farm: String?) {
        navState.update { it.copy(kharchaFarmFilter = farm) }
    }

    fun openNewKharchaForm() = navState.update { it.copy(showKharchaForm = true, editingKharcha = null) }
    fun openEditKharchaForm(entry: KharchaEntry) {
        if (entry.isFromStock) return
        navState.update { it.copy(showKharchaForm = true, editingKharcha = entry) }
    }
    fun dismissKharchaForm() = navState.update { it.copy(showKharchaForm = false, editingKharcha = null) }

    fun saveKharchaWithPhoto(entry: KharchaEntry, billPhotoUri: Uri?) {
        if (entry.isFromStock) return
        if (preferences.state.value.demoModeActive) {
            demoRepository.upsertKharcha(entry)
            navState.update {
                it.copy(showKharchaForm = false, editingKharcha = null, snackbarMessageRes = R.string.kharcha_saved_demo)
            }
            return
        }
        val session = realState.value.session
        if (session.googleSub.isBlank()) return
        val existing = realState.value.kharchas.firstOrNull { it.id == entry.id }
        val wifiOnly = preferences.state.value.wifiOnlyPhotoUpload
        viewModelScope.launch {
            var photoCompressFailed = false
            val compressed = if (billPhotoUri != null) {
                val f = PhotoProcessor.compressToPrivateStorage(getApplication(), billPhotoUri, entry.id, filePrefix = "bill")
                if (f == null) photoCompressFailed = true
                f
            } else null

            realRepo.enqueueKharchaSave(
                ownerSub = session.googleSub,
                entry = entry,
                existing = existing,
                compressedBillFile = compressed,
                wifiOnlyPhoto = wifiOnly,
            )
            navState.update {
                it.copy(
                    showKharchaForm = false,
                    editingKharcha = null,
                    snackbarMessageRes = if (photoCompressFailed) R.string.photo_compress_failed else R.string.kharcha_saved_queued,
                )
            }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun moveKharchaToTrash(entry: KharchaEntry) {
        if (entry.isFromStock) return
        if (preferences.state.value.demoModeActive) {
            demoRepository.moveKharchaToTrash(entry.id)
            navState.update { it.copy(snackbarMessageRes = R.string.kharcha_trashed_queued) }
            return
        }
        val session = realState.value.session
        if (session.googleSub.isBlank()) return
        viewModelScope.launch {
            realRepo.enqueueKharchaStatusChange(session.googleSub, entry, RecordStatus.KACHRA)
            navState.update { it.copy(snackbarMessageRes = R.string.kharcha_trashed_queued) }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun restoreKharchaFromTrash(entry: KharchaEntry) {
        if (entry.isFromStock) return
        if (preferences.state.value.demoModeActive) {
            demoRepository.restoreKharchaFromTrash(entry.id)
            navState.update { it.copy(snackbarMessageRes = R.string.kharcha_restored) }
            return
        }
        val session = realState.value.session
        if (session.googleSub.isBlank()) return
        viewModelScope.launch {
            realRepo.enqueueKharchaStatusChange(session.googleSub, entry, RecordStatus.CHALU)
            navState.update { it.copy(snackbarMessageRes = R.string.kharcha_restored) }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun openNewStockForm() = navState.update { it.copy(showStockForm = true, editingStock = null) }
    fun openEditStockForm(entry: StockEntry) = navState.update { it.copy(showStockForm = true, editingStock = entry) }
    fun dismissStockForm() = navState.update { it.copy(showStockForm = false, editingStock = null) }

    fun saveStock(entry: StockEntry) {
        val currentStocks = if (preferences.state.value.demoModeActive) demoRepository.stocks.value else realState.value.stocks
        if (entry.tarah == StockType.LAGA) {
            val valRes = StockFifoCalculator.validateNewLaga(currentStocks, entry, excludeEntryId = entry.id)
            if (!valRes.isAllowed) return
        }
        if (preferences.state.value.demoModeActive) {
            demoRepository.upsertStock(entry)
            val updatedBalances = StockFifoCalculator.calculateBalances(demoRepository.stocks.value, demoRepository.thresholds.value)
            LowStockNotifier.notifyIfNeeded(getApplication(), preferences.state.value.lowStockNotificationsEnabled, updatedBalances)
            navState.update {
                it.copy(showStockForm = false, editingStock = null, snackbarMessageRes = R.string.stock_saved_demo)
            }
            return
        }
        val session = realState.value.session
        if (session.googleSub.isBlank()) return
        val existing = realState.value.stocks.firstOrNull { it.id == entry.id }
        viewModelScope.launch {
            realRepo.enqueueStockSave(session.googleSub, entry, existing)
            navState.update {
                it.copy(showStockForm = false, editingStock = null, snackbarMessageRes = R.string.stock_saved_queued)
            }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun moveStockToTrash(entry: StockEntry) {
        if (preferences.state.value.demoModeActive) {
            demoRepository.moveStockToTrash(entry.id)
            navState.update { it.copy(snackbarMessageRes = R.string.stock_trashed_queued) }
            return
        }
        val session = realState.value.session
        if (session.googleSub.isBlank()) return
        viewModelScope.launch {
            realRepo.enqueueStockStatusChange(session.googleSub, entry, RecordStatus.KACHRA)
            navState.update { it.copy(snackbarMessageRes = R.string.stock_trashed_queued) }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun restoreStockFromTrash(entry: StockEntry) {
        if (preferences.state.value.demoModeActive) {
            demoRepository.restoreStockFromTrash(entry.id)
            navState.update { it.copy(snackbarMessageRes = R.string.stock_restored) }
            return
        }
        val session = realState.value.session
        if (session.googleSub.isBlank()) return
        viewModelScope.launch {
            realRepo.enqueueStockStatusChange(session.googleSub, entry, RecordStatus.CHALU)
            navState.update { it.copy(snackbarMessageRes = R.string.stock_restored) }
            if (checkNetworkConnected(getApplication()) && session.hasDriveToken && session.hasLinkedSheet) {
                syncNow(silent = true)
            }
        }
    }

    fun saveStockThreshold(groupKey: String, thresholdBaseQty: BigDecimal, unit: StockUnit) {
        if (preferences.state.value.demoModeActive) {
            demoRepository.setStockThreshold(groupKey, thresholdBaseQty)
            val updatedBalances = StockFifoCalculator.calculateBalances(demoRepository.stocks.value, demoRepository.thresholds.value)
            LowStockNotifier.notifyIfNeeded(getApplication(), preferences.state.value.lowStockNotificationsEnabled, updatedBalances)
            navState.update { it.copy(snackbarMessageRes = R.string.stock_limit_saved) }
            return
        }
        val session = realState.value.session
        if (session.googleSub.isBlank()) return
        viewModelScope.launch {
            realRepo.saveStockThreshold(session.googleSub, groupKey, thresholdBaseQty, unit)
            navState.update { it.copy(snackbarMessageRes = R.string.stock_limit_saved) }
        }
    }

    fun resetDemo(messageRes: Int) {
        if (!preferences.state.value.demoModeActive) return
        demoRepository.resetDemo()
        preferences.saveDraftJson(null)
        navState.update { it.copy(snackbarMessageRes = messageRes) }
    }

    private fun checkNetworkConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
