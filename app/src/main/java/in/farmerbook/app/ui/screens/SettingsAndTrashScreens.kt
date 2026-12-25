package `in`.farmerbook.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import `in`.farmerbook.app.BuildConfig
import `in`.farmerbook.app.R
import `in`.farmerbook.app.data.preferences.AppLanguage
import `in`.farmerbook.app.data.preferences.AppThemeMode
import `in`.farmerbook.app.data.preferences.UserPreferences
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiSummary
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.ui.components.EmptyStateCard
import `in`.farmerbook.app.ui.components.IndianDateFormatter
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    isRealSheetMode: Boolean,
    connectedSheetName: String,
    connectedSpreadsheetId: String = "",
    connectedAccountEmail: String,
    isRefreshingSheet: Boolean,
    isBackingUpSheet: Boolean = false,
    pendingDataCount: Int = 0,
    pendingPhotoCount: Int = 0,
    conflictCount: Int = 0,
    isOnline: Boolean = true,
    jaanchIssueCount: Int = 0,
    trashCount: Int,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectTheme: (AppThemeMode) -> Unit,
    onToggleWifiOnlyPhoto: (Boolean) -> Unit,
    onToggleLowStockNotif: (Boolean) -> Unit,
    onSaveBusinessName: (String) -> Unit = {},
    onPickBusinessLogo: (Uri) -> Unit = {},
    onRemoveBusinessLogo: () -> Unit = {},
    onOpenJaanch: () -> Unit = {},
    onCreateBackupCopy: () -> Unit = {},
    onOpenTrash: () -> Unit,
    onResetDemo: () -> Unit,
    onStartGoogle: () -> Unit,
    onRefreshSheet: () -> Unit,
    onSwitchToDemo: () -> Unit,
    onLogout: () -> Unit,
    onRequestAccountDelete: () -> Unit = {},
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val statusColors = FarmerBookThemeTokens.status
    var businessNameInput by remember(prefs.businessName) { mutableStateOf(prefs.businessName) }
    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onPickBusinessLogo(uri)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Google Account & Sheet status card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.settings_account_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (isRealSheetMode) {
                            if (connectedAccountEmail.isNotBlank()) {
                                Text(
                                    text = connectedAccountEmail,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = stringResource(R.string.settings_sheet_label, connectedSheetName.ifBlank { "—" }),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onRefreshSheet,
                                    enabled = !isRefreshingSheet,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_refresh_sheet_btn"),
                                ) {
                                    if (isRefreshingSheet) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.settings_refresh_sheet))
                                }
                            }
                            if (connectedSpreadsheetId.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        val sheetUrl = "https://docs.google.com/spreadsheets/d/$connectedSpreadsheetId/edit"
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sheetUrl)))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_open_sheet_btn"),
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.settings_open_sheet))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onSwitchToDemo,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_switch_demo_btn"),
                                ) {
                                    Text(stringResource(R.string.settings_switch_to_demo))
                                }
                                OutlinedButton(
                                    onClick = onLogout,
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("settings_logout_btn"),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.settings_logout))
                                }
                            }
                            // Sync status summary
                            HorizontalDivider(color = statusColors.cardBorder)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val allSynced = pendingDataCount == 0 && pendingPhotoCount == 0 && conflictCount == 0
                                Icon(
                                    imageVector = if (allSynced && isOnline) Icons.Outlined.CheckCircle else Icons.Outlined.Sync,
                                    contentDescription = null,
                                    tint = if (allSynced && isOnline) statusColors.ok else statusColors.warning,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.settings_sync_status_title),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = when {
                                            !isOnline -> stringResource(R.string.settings_sync_status_offline)
                                            allSynced -> stringResource(R.string.settings_sync_status_all_ok)
                                            else -> stringResource(R.string.settings_sync_status_pending, pendingDataCount, pendingPhotoCount, conflictCount)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.demo_banner_info),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = onStartGoogle,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_google_login_btn"),
                            ) {
                                Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.onboarding_start_google))
                            }
                        }
                    }
                }

                // Business Name & Logo for PDF Receipts & Reports
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.settings_business_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.settings_business_name_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = businessNameInput,
                            onValueChange = { businessNameInput = it },
                            label = { Text(stringResource(R.string.settings_business_name_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("settings_business_name_input"),
                        )
                        Button(
                            onClick = { onSaveBusinessName(businessNameInput) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_business_save_btn"),
                        ) {
                            Text(stringResource(R.string.settings_business_save))
                        }
                        HorizontalDivider(color = statusColors.cardBorder)
                        Text(
                            text = stringResource(R.string.settings_business_logo),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val logoFile = remember(prefs.businessLogoPath) {
                            prefs.businessLogoPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (logoFile != null) {
                                AsyncImage(
                                    model = logoFile,
                                    contentDescription = stringResource(R.string.settings_business_logo),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)),
                                )
                            } else {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(56.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.Image, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("settings_logo_pick_btn"),
                                ) {
                                    Text(stringResource(R.string.settings_logo_pick))
                                }
                                if (logoFile != null) {
                                    OutlinedButton(
                                        onClick = onRemoveBusinessLogo,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("settings_logo_remove_btn"),
                                    ) {
                                        Text(stringResource(R.string.settings_logo_remove))
                                    }
                                }
                            }
                        }
                    }
                }

                // Drive Backup Copy card
                if (isRealSheetMode) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_backup_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.settings_backup_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = onCreateBackupCopy,
                                enabled = !isBackingUpSheet,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_backup_copy_btn"),
                            ) {
                                if (isBackingUpSheet) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_backup_btn))
                            }
                        }
                    }
                }

                // Language selector
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = prefs.language == AppLanguage.HINGLISH,
                                onClick = { onSelectLanguage(AppLanguage.HINGLISH) },
                                label = { Text(stringResource(R.string.lang_hinglish)) },
                                modifier = Modifier.testTag("settings_lang_hinglish"),
                            )
                            FilterChip(
                                selected = prefs.language == AppLanguage.HINDI,
                                onClick = { onSelectLanguage(AppLanguage.HINDI) },
                                label = { Text(stringResource(R.string.lang_hindi)) },
                                modifier = Modifier.testTag("settings_lang_hindi"),
                            )
                            FilterChip(
                                selected = prefs.language == AppLanguage.ENGLISH,
                                onClick = { onSelectLanguage(AppLanguage.ENGLISH) },
                                label = { Text(stringResource(R.string.lang_english)) },
                                modifier = Modifier.testTag("settings_lang_english"),
                            )
                        }
                    }
                }

                // Theme selector (System / Light / Dark)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = prefs.themeMode == AppThemeMode.SYSTEM,
                                onClick = { onSelectTheme(AppThemeMode.SYSTEM) },
                                label = { Text(stringResource(R.string.theme_system)) },
                            )
                            FilterChip(
                                selected = prefs.themeMode == AppThemeMode.LIGHT,
                                onClick = { onSelectTheme(AppThemeMode.LIGHT) },
                                label = { Text(stringResource(R.string.theme_light)) },
                                modifier = Modifier.testTag("settings_theme_light"),
                            )
                            FilterChip(
                                selected = prefs.themeMode == AppThemeMode.DARK,
                                onClick = { onSelectTheme(AppThemeMode.DARK) },
                                label = { Text(stringResource(R.string.theme_dark)) },
                                modifier = Modifier.testTag("settings_theme_dark"),
                            )
                        }
                    }
                }

                // Wi-Fi only photo upload toggle (default OFF)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = stringResource(R.string.setting_wifi_only_photo),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.setting_wifi_only_photo_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = prefs.wifiOnlyPhotoUpload,
                            onCheckedChange = onToggleWifiOnlyPhoto,
                            modifier = Modifier.testTag("settings_wifi_only_switch"),
                        )
                    }
                }

                // Low-stock notification toggle (default OFF; opt-in with runtime POST_NOTIFICATIONS on Android 13+)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = stringResource(R.string.setting_low_stock_notif),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.setting_low_stock_notif_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = prefs.lowStockNotificationsEnabled,
                            onCheckedChange = onToggleLowStockNotif,
                            modifier = Modifier.testTag("settings_low_stock_notif_switch"),
                        )
                    }
                }

                // Jaanch (read-only error finder)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenJaanch)
                        .testTag("settings_jaanch_row"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.FactCheck,
                            contentDescription = null,
                            tint = if (jaanchIssueCount > 0) statusColors.warning else statusColors.ok,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.jaanch_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.jaanch_settings_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = jaanchIssueCount.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (jaanchIssueCount > 0) statusColors.warning else statusColors.ok,
                        )
                    }
                }

                // Trash (30-day restore display window)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenTrash)
                        .testTag("settings_trash_row"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_trash), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.trash_restore_window), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = trashCount.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                // Demo reset
                if (prefs.demoModeActive) {
                    OutlinedButton(
                        onClick = onResetDemo,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_reset_demo_btn"),
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_reset_demo))
                    }
                }

                // Account Delete card (in-app Play Store compliance)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.account_delete_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = stringResource(R.string.account_delete_card_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onRequestAccountDelete,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_account_delete_btn"),
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.account_delete_btn),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                // About (single-source support_email + Privacy Policy & Account Deletion web links)
                val privacyUrl = stringResource(R.string.privacy_policy_url)
                val deleteWebUrl = stringResource(R.string.account_delete_url)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.settings_about), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                        Text(
                            text = stringResource(
                                R.string.settings_about_body,
                                BuildConfig.VERSION_NAME,
                                BuildConfig.APPLICATION_ID,
                                stringResource(R.string.support_email),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = stringResource(R.string.settings_revoke_google_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(privacyUrl)))
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("settings_privacy_policy_btn"),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_privacy_policy))
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(deleteWebUrl)))
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("settings_account_delete_web_btn"),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_account_delete_page))
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/permissions")))
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("settings_google_permissions_btn"),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_open_google_permissions))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    trashBiltis: List<Bilti>,
    summariesById: Map<String, BiltiSummary>,
    onRestore: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val statusColors = FarmerBookThemeTokens.status

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.trash_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.trash_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                if (trashBiltis.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = stringResource(R.string.trash_empty),
                            body = stringResource(R.string.trash_note),
                        )
                    }
                } else {
                    items(trashBiltis, key = { it.biltiId }) { b ->
                        val s = summariesById[b.biltiId]
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, statusColors.cardBorder),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(b.party, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${b.dinak.format(IndianDateFormatter)} · ${b.farm} · ${s?.let { MathAndFormat.formatIndianRupees(it.totalRakam) } ?: ""}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Button(
                                    onClick = { onRestore(b.biltiId) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("restore_${b.biltiId}"),
                                ) {
                                    Icon(Icons.Filled.Restore, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_restore))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UpcomingModuleInfoScreen(isStock: Boolean) {
    val statusColors = FarmerBookThemeTokens.status
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier.widthIn(max = 480.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, statusColors.cardBorder),
            shape = MaterialTheme.shapes.large,
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = if (isStock) Icons.Outlined.Inventory2 else Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(if (isStock) R.string.phase5_stock_title else R.string.phase5_kharcha_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = stringResource(if (isStock) R.string.phase5_stock_body else R.string.phase5_kharcha_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
