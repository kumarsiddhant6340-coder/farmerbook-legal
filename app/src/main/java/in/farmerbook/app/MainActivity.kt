package `in`.farmerbook.app

import android.Manifest
import android.app.Activity
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import `in`.farmerbook.app.data.preferences.AppThemeMode
import `in`.farmerbook.app.ui.LocalizedContent
import `in`.farmerbook.app.ui.components.DemoBadge
import `in`.farmerbook.app.data.local.PhotoStatuses
import `in`.farmerbook.app.data.local.SyncStatuses
import `in`.farmerbook.app.ui.screens.BikriListScreen
import `in`.farmerbook.app.ui.screens.BiltiDetailScreen
import `in`.farmerbook.app.ui.screens.BiltiFormScreen
import `in`.farmerbook.app.ui.screens.ConflictResolutionDialog
import `in`.farmerbook.app.ui.screens.GoogleSetupOverlay
import `in`.farmerbook.app.data.notifications.LowStockNotifier
import `in`.farmerbook.app.data.pdf.FarmerBookPdfGenerator
import `in`.farmerbook.app.data.pdf.PdfReportBuilders
import `in`.farmerbook.app.ui.components.IndianDateFormatter
import `in`.farmerbook.app.ui.screens.HisabDetailScreen
import `in`.farmerbook.app.ui.screens.HisabScreen
import `in`.farmerbook.app.ui.screens.HomeScreen
import `in`.farmerbook.app.ui.screens.JaanchScreen
import `in`.farmerbook.app.ui.screens.KharchaFormDialog
import `in`.farmerbook.app.ui.screens.KharchaScreen
import `in`.farmerbook.app.ui.screens.LogoutPendingWarningDialog
import `in`.farmerbook.app.ui.screens.OnboardingScreen
import `in`.farmerbook.app.ui.screens.SettingsScreen
import `in`.farmerbook.app.ui.screens.SheetBadge
import `in`.farmerbook.app.ui.screens.StockFormDialog
import `in`.farmerbook.app.ui.screens.StockScreen
import `in`.farmerbook.app.ui.screens.SyncStatusBanner
import `in`.farmerbook.app.ui.screens.TrashScreen
import `in`.farmerbook.app.ui.theme.FarmerBookTheme
import `in`.farmerbook.app.ui.viewmodel.DateFilterMode
import `in`.farmerbook.app.ui.viewmodel.FarmerBookUiState
import `in`.farmerbook.app.ui.viewmodel.FarmerBookViewModel
import `in`.farmerbook.app.ui.viewmodel.HisabTab
import `in`.farmerbook.app.ui.viewmodel.MainTab
import `in`.farmerbook.app.ui.viewmodel.OverlayScreen
import `in`.farmerbook.app.ui.viewmodel.RealSheetFlowState

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: FarmerBookViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()

            val driveConsentLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartIntentSenderForResult(),
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    vm.onDriveConsentIntentResult(result.data)
                } else {
                    vm.onDriveConsentCancelled()
                }
            }

            LaunchedEffect(vm) {
                vm.driveConsentIntent.collect { sender ->
                    driveConsentLauncher.launch(IntentSenderRequest.Builder(sender).build())
                }
            }

            val darkTheme = when (state.prefs.themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            val notifPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (granted) {
                    vm.setLowStockNotificationsEnabled(true)
                } else {
                    vm.onNotificationPermissionDenied()
                }
            }

            val onToggleLowStockNotif: (Boolean) -> Unit = { enable ->
                if (!enable) {
                    vm.setLowStockNotificationsEnabled(false)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !LowStockNotifier.hasPermission(this@MainActivity)
                ) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    vm.setLowStockNotificationsEnabled(true)
                }
            }

            LocalizedContent(language = state.prefs.language) {
                FarmerBookTheme(darkTheme = darkTheme) {
                    FarmerBookRoot(
                        state = state,
                        vm = vm,
                        activity = this@MainActivity,
                        onToggleLowStockNotif = onToggleLowStockNotif,
                    )
                }
            }
        }
    }
}

@Composable
private fun FarmerBookRoot(
    state: FarmerBookUiState,
    vm: FarmerBookViewModel,
    activity: Activity?,
    onToggleLowStockNotif: (Boolean) -> Unit,
) {
    val localizedContext = LocalContext.current

    if (state.showKharchaForm) {
        KharchaFormDialog(
            existing = state.editingKharcha,
            farms = state.farms,
            bhags = state.bhags,
            isDemoMode = state.prefs.demoModeActive,
            today = state.today,
            onSave = vm::saveKharchaWithPhoto,
            onDismiss = vm::dismissKharchaForm,
        )
    }

    if (state.showStockForm) {
        StockFormDialog(
            existing = state.editingStock,
            allStocks = state.allStocks,
            farms = state.farms,
            today = state.today,
            onSave = vm::saveStock,
            onDismiss = vm::dismissStockForm,
        )
    }

    val pendingLogoutCount = state.logoutWarningPendingCount
    if (pendingLogoutCount != null) {
        LogoutPendingWarningDialog(
            pendingCount = pendingLogoutCount,
            onConfirmLogout = vm::confirmLogout,
            onCancel = vm::dismissLogoutWarning,
        )
    }

    when (val delStep = state.accountDeleteStep) {
        `in`.farmerbook.app.ui.viewmodel.AccountDeleteStep.None -> Unit
        is `in`.farmerbook.app.ui.viewmodel.AccountDeleteStep.ConfirmLocalWipe -> {
            `in`.farmerbook.app.ui.screens.AccountDeleteConfirmDialog(
                pendingCount = delStep.pendingCount,
                onContinue = vm::proceedAccountDeleteToDriveChoice,
                onCancel = vm::dismissAccountDelete,
            )
        }
        `in`.farmerbook.app.ui.viewmodel.AccountDeleteStep.ChooseDriveAction -> {
            `in`.farmerbook.app.ui.screens.AccountDeleteDriveChoiceDialog(
                onKeepInDrive = { vm.executeAccountDelete(trashDriveFiles = false) },
                onTrashDriveFiles = { vm.executeAccountDelete(trashDriveFiles = true) },
                onCancel = vm::dismissAccountDelete,
            )
        }
        `in`.farmerbook.app.ui.viewmodel.AccountDeleteStep.InProgress -> {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                title = { Text(stringResource(R.string.account_delete_in_progress)) },
                text = {
                    androidx.compose.material3.CircularProgressIndicator()
                },
            )
        }
    }

    val activeConflict = state.activeConflict
    if (activeConflict != null) {
        ConflictResolutionDialog(
            conflict = activeConflict,
            onKeepLocal = { vm.resolveConflictKeepLocal(activeConflict.queueId) },
            onKeepSheet = { vm.resolveConflictKeepSheet(activeConflict.queueId) },
            onDismiss = vm::dismissConflictDialog,
        )
    }

    val flow = state.realSheetFlowState
    val showGoogleOverlay = flow != RealSheetFlowState.Idle && flow != RealSheetFlowState.Connected
    val showOnboarding = !state.prefs.onboardingCompleted

    if (showGoogleOverlay && flow != RealSheetFlowState.MissingClientId) {
        GoogleSetupOverlay(
            flowState = flow,
            onConfirmDrivePermission = { activity?.let(vm::requestDrivePermission) },
            onRetryDrivePermission = { activity?.let(vm::requestDrivePermission) },
            onRetrySignIn = { activity?.let(vm::startGoogleSignIn) },
            onRetrySearch = vm::discoverAndLoadSheet,
            onCreateNewSheet = vm::createNewSheet,
            onPickSheet = vm::pickExistingSheet,
            onSwitchToDemo = vm::startDemo,
            onCancelToOnboarding = vm::logout,
            onDismissDialog = vm::dismissGoogleSetupDialog,
        )
        return
    }

    if (flow == RealSheetFlowState.MissingClientId) {
        GoogleSetupOverlay(
            flowState = flow,
            onConfirmDrivePermission = {},
            onRetryDrivePermission = {},
            onRetrySignIn = {},
            onRetrySearch = {},
            onCreateNewSheet = { _, _ -> },
            onPickSheet = {},
            onSwitchToDemo = vm::startDemo,
            onCancelToOnboarding = vm::dismissGoogleSetupDialog,
            onDismissDialog = vm::dismissGoogleSetupDialog,
        )
    }

    if (showOnboarding) {
        OnboardingScreen(
            selectedLanguage = state.prefs.language,
            onSelectLanguage = vm::setLanguage,
            onStartDemo = vm::startDemo,
            onStartGoogle = { activity?.let(vm::startGoogleSignIn) },
        )
        return
    }

    when (val overlay = state.currentOverlay) {
        is OverlayScreen.BiltiDetail -> {
            val bilti = state.allBiltis.firstOrNull { it.biltiId == overlay.biltiId }
            if (bilti == null) {
                vm.popOverlay()
            } else {
                val meta = state.syncMetaById[bilti.biltiId]
                BiltiDetailScreen(
                    bilti = bilti,
                    isDemoMode = state.prefs.demoModeActive,
                    syncStatus = meta?.syncStatus ?: SyncStatuses.SYNCED,
                    localPhotoPath = meta?.localPhotoPath.orEmpty(),
                    photoUploadStatus = meta?.photoUploadStatus ?: PhotoStatuses.NONE,
                    onAttachPhoto = if (state.isRealSheetMode) { uri -> vm.attachPhotoToBilti(bilti.biltiId, uri) } else null,
                    onRetrySync = if (state.isRealSheetMode) { -> vm.syncNow(silent = false) } else null,
                    onReviewConflict = if (state.isRealSheetMode) { -> vm.openConflictForBilti(bilti.biltiId) } else null,
                    onBack = vm::popOverlay,
                    onEdit = { vm.pushOverlay(OverlayScreen.BiltiForm(editBiltiId = bilti.biltiId)) },
                    onDeleteToTrash = { vm.moveToTrash(bilti.biltiId, R.string.detail_delete_title) },
                    onSharePdf = {
                        val labels = FarmerBookPdfGenerator.localizedLabels(localizedContext, state.prefs.language)
                        val spec = PdfReportBuilders.buildBiltiParchi(
                            bilti = bilti,
                            businessName = state.prefs.businessName,
                            businessLogoPath = state.prefs.businessLogoPath,
                            isDemoMode = state.prefs.demoModeActive,
                            labels = labels,
                            today = state.today,
                        )
                        vm.exportAndSharePdf(localizedContext, spec, printInstead = false)
                    },
                    onPrintPdf = {
                        val labels = FarmerBookPdfGenerator.localizedLabels(localizedContext, state.prefs.language)
                        val spec = PdfReportBuilders.buildBiltiParchi(
                            bilti = bilti,
                            businessName = state.prefs.businessName,
                            businessLogoPath = state.prefs.businessLogoPath,
                            isDemoMode = state.prefs.demoModeActive,
                            labels = labels,
                            today = state.today,
                        )
                        vm.exportAndSharePdf(localizedContext, spec, printInstead = true)
                    },
                    onSaveFilledAmounts = { amounts ->
                        vm.updateLineAmounts(bilti.biltiId, amounts, R.string.form_saved_demo)
                    },
                )
            }
        }
        is OverlayScreen.BiltiForm -> {
            val existing = overlay.editBiltiId?.let { id -> state.allBiltis.firstOrNull { it.biltiId == id } }
            val existingMeta = existing?.let { state.syncMetaById[it.biltiId] }
            BiltiFormScreen(
                existingBilti = existing,
                allBiltis = state.allBiltis,
                parties = state.parties,
                farms = state.farms,
                maals = state.maals,
                varietiesByMaal = state.varietiesByMaal,
                isDemoMode = state.prefs.demoModeActive,
                existingLocalPhotoPath = existingMeta?.localPhotoPath.orEmpty(),
                savedDraftJson = if (existing == null) vm.readDraft() else null,
                onSaveDraft = vm::saveDraft,
                onOpenExistingDuplicate = { dupId ->
                    vm.replaceTopOverlay(OverlayScreen.BiltiDetail(dupId))
                },
                onSave = { saved -> vm.saveBilti(saved, R.string.form_saved_demo) },
                onSaveWithPhoto = { saved, photoUri ->
                    vm.saveBiltiWithPhoto(saved, photoUri, R.string.form_saved_demo)
                },
                onBack = vm::popOverlay,
            )
        }
        OverlayScreen.Settings -> {
            SettingsScreen(
                prefs = state.prefs,
                isRealSheetMode = state.isRealSheetMode,
                connectedSheetName = state.connectedSheetName,
                connectedSpreadsheetId = state.connectedSpreadsheetId,
                connectedAccountEmail = state.connectedAccountEmail,
                isRefreshingSheet = state.isRefreshingSheet,
                isBackingUpSheet = state.isBackingUpSheet,
                pendingDataCount = state.pendingDataCount,
                pendingPhotoCount = state.pendingPhotoCount,
                conflictCount = state.conflictItems.size,
                isOnline = state.isOnline,
                jaanchIssueCount = state.jaanchIssues.size,
                trashCount = state.trashBiltis.size,
                onSelectLanguage = vm::setLanguage,
                onSelectTheme = vm::setThemeMode,
                onToggleWifiOnlyPhoto = vm::setWifiOnlyPhoto,
                onToggleLowStockNotif = onToggleLowStockNotif,
                onSaveBusinessName = vm::setBusinessName,
                onPickBusinessLogo = vm::updateBusinessLogo,
                onRemoveBusinessLogo = vm::removeBusinessLogo,
                onOpenJaanch = { vm.pushOverlay(OverlayScreen.Jaanch) },
                onCreateBackupCopy = vm::createBackupCopy,
                onOpenTrash = { vm.pushOverlay(OverlayScreen.Trash) },
                onResetDemo = { vm.resetDemo(R.string.settings_reset_demo_done) },
                onStartGoogle = { activity?.let(vm::startGoogleSignIn) },
                onRefreshSheet = { vm.refreshRealSheet(silent = true) },
                onSwitchToDemo = vm::startDemo,
                onLogout = vm::requestLogout,
                onRequestAccountDelete = vm::requestAccountDelete,
                onBack = vm::popOverlay,
            )
        }
        OverlayScreen.Jaanch -> {
            JaanchScreen(
                issues = state.jaanchIssues,
                onFixIssue = vm::fixJaanchIssue,
                onBack = vm::popOverlay,
            )
        }
        OverlayScreen.Trash -> {
            TrashScreen(
                trashBiltis = state.trashBiltis,
                summariesById = state.summariesById,
                onRestore = { id -> vm.restoreFromTrash(id, R.string.trash_restored) },
                onBack = vm::popOverlay,
            )
        }
        is OverlayScreen.HisabDetail -> {
            HisabDetailScreen(
                state = state,
                tab = overlay.tab,
                key = overlay.key,
                label = overlay.label,
                onBack = vm::popOverlay,
                onSeeEntriesInBikri = { vm.jumpToBikriForHisab(overlay.tab, overlay.key, overlay.label) },
                onOpenBilti = { id -> vm.pushOverlay(OverlayScreen.BiltiDetail(id)) },
            )
        }
        OverlayScreen.None -> {
            MainTabShell(state = state, vm = vm)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTabShell(
    state: FarmerBookUiState,
    vm: FarmerBookViewModel,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.snackbarMessageRes) {
        val resId = state.snackbarMessageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(resId))
        vm.clearSnackbar()
    }

    val titleRes = when (state.activeTab) {
        MainTab.HOME -> R.string.app_name
        MainTab.BIKRI -> R.string.nav_bikri
        MainTab.HISAB -> R.string.nav_hisab
        MainTab.KHARCHA -> R.string.nav_kharcha
        MainTab.STOCK -> R.string.nav_stock
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(titleRes),
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (state.isRealSheetMode) {
                                    SheetBadge()
                                } else {
                                    DemoBadge()
                                }
                            }
                        },
                        actions = {
                            if (state.isRealSheetMode) {
                                IconButton(
                                    onClick = { vm.refreshRealSheet(silent = true) },
                                    modifier = Modifier.testTag("top_refresh_sheet_btn"),
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.action_refresh))
                                }
                            }
                            IconButton(
                                onClick = { vm.pushOverlay(OverlayScreen.Settings) },
                                modifier = Modifier.testTag("open_settings_btn"),
                            ) {
                                Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.cd_settings))
                            }
                        },
                    )
                    if (state.isRealSheetMode) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                                Text(
                                    text = stringResource(
                                        R.string.sheet_connected_info,
                                        state.connectedSheetName.ifBlank { "Hisaab" },
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (state.realRawNumberErrorCount > 0) {
                                    Text(
                                        text = stringResource(R.string.sheet_raw_errors_note, state.realRawNumberErrorCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                        SyncStatusBanner(
                            pendingDataCount = state.pendingDataCount,
                            failedDataCount = state.failedDataCount,
                            conflictCount = state.conflictItems.size,
                            pendingPhotoCount = state.pendingPhotoCount,
                            isSyncing = state.isSyncing,
                            isOnline = state.isOnline,
                            onSyncNow = { vm.syncNow(silent = false) },
                            onReviewConflict = vm::openFirstConflict,
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.demo_banner_info),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                val (fabDescRes, fabAction) = when (state.activeTab) {
                    MainTab.KHARCHA -> R.string.cd_add_kharcha to { vm.openNewKharchaForm() }
                    MainTab.STOCK -> R.string.cd_add_stock to { vm.openNewStockForm() }
                    else -> R.string.cd_add_bilti to { vm.pushOverlay(OverlayScreen.BiltiForm()) }
                }
                FloatingActionButton(
                    onClick = fabAction,
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                    modifier = Modifier.size(60.dp).testTag("fab_add_bilti"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(fabDescRes),
                        modifier = Modifier.size(30.dp),
                    )
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { vm.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = null,
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tabLabelRes(tab)),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        MainTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { vm.selectTab(tab) },
                                icon = { Icon(tabIcon(tab, selected), contentDescription = null) },
                                label = { Text(stringResource(tabLabelRes(tab)), maxLines = 1) },
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (state.activeTab) {
                        MainTab.HOME -> HomeScreen(
                            state = state,
                            onSelectDateMode = vm::setHomeDateMode,
                            onOpenBiltiDetail = { vm.pushOverlay(OverlayScreen.BiltiDetail(it)) },
                            onOpenPendingAmounts = vm::jumpToBikriPendingAmounts,
                            onOpenNewBilti = { vm.pushOverlay(OverlayScreen.BiltiForm()) },
                        )
                        MainTab.BIKRI -> BikriListScreen(
                            state = state,
                            onUpdateFilter = vm::updateBikriFilter,
                            onOpenDetail = { vm.pushOverlay(OverlayScreen.BiltiDetail(it)) },
                            onOpenTrash = { vm.pushOverlay(OverlayScreen.Trash) },
                            onOpenNewBilti = { vm.pushOverlay(OverlayScreen.BiltiForm()) },
                        )
                        MainTab.HISAB -> HisabScreen(
                            state = state,
                            onSelectDateMode = vm::setHomeDateMode,
                            onSelectTab = vm::selectHisabTab,
                            onOpenDetail = { tab, key, label ->
                                vm.pushOverlay(OverlayScreen.HisabDetail(tab, key, label))
                            },
                            onSharePdf = { tab ->
                                val labels = FarmerBookPdfGenerator.localizedLabels(context, state.prefs.language)
                                val filterText = formatDateFilterLabel(context, state.homeDateMode, state.homeCustomStart, state.homeCustomEnd)
                                val spec = when (tab) {
                                    HisabTab.MAAL -> PdfReportBuilders.buildMaalReport(
                                        maalRows = state.maalRows(),
                                        filterSummary = filterText,
                                        businessName = state.prefs.businessName,
                                        businessLogoPath = state.prefs.businessLogoPath,
                                        isDemoMode = state.prefs.demoModeActive,
                                        labels = labels,
                                        today = state.today,
                                    )
                                    HisabTab.PARTY -> PdfReportBuilders.buildGroupReport(
                                        title = labels.partyReportTitle,
                                        fileSlug = "party_hisab",
                                        rowsInput = state.groupRows(HisabTab.PARTY),
                                        filterSummary = filterText,
                                        businessName = state.prefs.businessName,
                                        businessLogoPath = state.prefs.businessLogoPath,
                                        isDemoMode = state.prefs.demoModeActive,
                                        labels = labels,
                                        today = state.today,
                                    )
                                    HisabTab.FARM -> PdfReportBuilders.buildGroupReport(
                                        title = labels.farmReportTitle,
                                        fileSlug = "farm_hisab",
                                        rowsInput = state.groupRows(HisabTab.FARM),
                                        filterSummary = filterText,
                                        businessName = state.prefs.businessName,
                                        businessLogoPath = state.prefs.businessLogoPath,
                                        isDemoMode = state.prefs.demoModeActive,
                                        labels = labels,
                                        today = state.today,
                                    )
                                    HisabTab.DAY -> PdfReportBuilders.buildGroupReport(
                                        title = labels.dayReportTitle,
                                        fileSlug = "day_hisab",
                                        rowsInput = state.groupRows(HisabTab.DAY),
                                        filterSummary = filterText,
                                        businessName = state.prefs.businessName,
                                        businessLogoPath = state.prefs.businessLogoPath,
                                        isDemoMode = state.prefs.demoModeActive,
                                        labels = labels,
                                        today = state.today,
                                    )
                                    HisabTab.MONTH -> PdfReportBuilders.buildGroupReport(
                                        title = labels.monthReportTitle,
                                        fileSlug = "month_hisab",
                                        rowsInput = state.groupRows(HisabTab.MONTH),
                                        filterSummary = filterText,
                                        businessName = state.prefs.businessName,
                                        businessLogoPath = state.prefs.businessLogoPath,
                                        isDemoMode = state.prefs.demoModeActive,
                                        labels = labels,
                                        today = state.today,
                                    )
                                }
                                vm.exportAndSharePdf(context, spec, printInstead = false)
                            },
                        )
                        MainTab.KHARCHA -> {
                            val stockTagLabel = stringResource(R.string.kharcha_stock_se_tag)
                            val kharchaSummary = state.kharchaSummary(stockTagLabel)
                            KharchaScreen(
                                summary = kharchaSummary,
                                trashEntries = state.trashKharchas,
                                farms = state.farms,
                                bhags = state.bhags,
                                selectedFarm = state.kharchaFarmFilter,
                                dateMode = state.kharchaDateMode,
                                isRealSheetMode = state.isRealSheetMode,
                                metaById = state.kharchaMetaById,
                                today = state.today,
                                onSelectDateMode = vm::setKharchaDateMode,
                                onSelectFarm = vm::setKharchaFarmFilter,
                                onEditEntry = vm::openEditKharchaForm,
                                onTrashEntry = vm::moveKharchaToTrash,
                                onRestoreEntry = vm::restoreKharchaFromTrash,
                                onOpenNewForm = vm::openNewKharchaForm,
                                onSharePdf = {
                                    val labels = FarmerBookPdfGenerator.localizedLabels(context, state.prefs.language)
                                    val dateStr = formatDateFilterLabel(context, state.kharchaDateMode, state.kharchaCustomStart, state.kharchaCustomEnd)
                                    val farmStr = state.kharchaFarmFilter ?: context.getString(R.string.kharcha_filter_all)
                                    val spec = PdfReportBuilders.buildKharchaReport(
                                        summary = kharchaSummary,
                                        filterSummary = "$dateStr · $farmStr",
                                        businessName = state.prefs.businessName,
                                        businessLogoPath = state.prefs.businessLogoPath,
                                        isDemoMode = state.prefs.demoModeActive,
                                        labels = labels,
                                        today = state.today,
                                    )
                                    vm.exportAndSharePdf(context, spec, printInstead = false)
                                },
                            )
                        }
                        MainTab.STOCK -> StockScreen(
                            balances = state.stockBalances,
                            activeHistory = state.activeStocks,
                            trashHistory = state.trashStocks,
                            farms = state.farms,
                            isRealSheetMode = state.isRealSheetMode,
                            syncStatusById = state.stockSyncStatusById,
                            onEditEntry = vm::openEditStockForm,
                            onTrashEntry = vm::moveStockToTrash,
                            onRestoreEntry = vm::restoreStockFromTrash,
                            onSaveThreshold = vm::saveStockThreshold,
                            onOpenNewForm = vm::openNewStockForm,
                            onSharePdf = { filteredBalances ->
                                val labels = FarmerBookPdfGenerator.localizedLabels(context, state.prefs.language)
                                val spec = PdfReportBuilders.buildStockReport(
                                    balances = filteredBalances,
                                    filterSummary = context.getString(R.string.stock_tab_all),
                                    businessName = state.prefs.businessName,
                                    businessLogoPath = state.prefs.businessLogoPath,
                                    isDemoMode = state.prefs.demoModeActive,
                                    labels = labels,
                                    today = state.today,
                                )
                                vm.exportAndSharePdf(context, spec, printInstead = false)
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun tabLabelRes(tab: MainTab): Int = when (tab) {
    MainTab.HOME -> R.string.nav_home
    MainTab.BIKRI -> R.string.nav_bikri
    MainTab.HISAB -> R.string.nav_hisab
    MainTab.KHARCHA -> R.string.nav_kharcha
    MainTab.STOCK -> R.string.nav_stock
}

private fun tabIcon(tab: MainTab, selected: Boolean) = when (tab) {
    MainTab.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
    MainTab.BIKRI -> if (selected) Icons.Filled.Storefront else Icons.Outlined.Storefront
    MainTab.HISAB -> if (selected) Icons.Filled.Assessment else Icons.Outlined.Assessment
    MainTab.KHARCHA -> if (selected) Icons.AutoMirrored.Filled.ReceiptLong else Icons.AutoMirrored.Outlined.ReceiptLong
    MainTab.STOCK -> if (selected) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2
}

private fun formatDateFilterLabel(
    context: android.content.Context,
    mode: DateFilterMode,
    start: java.time.LocalDate?,
    end: java.time.LocalDate?,
): String = when (mode) {
    DateFilterMode.TODAY -> context.getString(R.string.filter_today)
    DateFilterMode.THIS_MONTH -> context.getString(R.string.filter_this_month)
    DateFilterMode.THIS_FY -> context.getString(R.string.filter_this_fy)
    DateFilterMode.ALL -> context.getString(R.string.filter_all_time)
    DateFilterMode.CUSTOM -> {
        val s = start?.format(IndianDateFormatter) ?: ""
        val e = end?.format(IndianDateFormatter) ?: ""
        "$s - $e".trim(' ', '-')
    }
}
