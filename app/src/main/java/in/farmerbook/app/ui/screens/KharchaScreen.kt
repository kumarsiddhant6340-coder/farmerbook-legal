package `in`.farmerbook.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import `in`.farmerbook.app.R
import `in`.farmerbook.app.data.local.PhotoStatuses
import `in`.farmerbook.app.data.local.SyncStatuses
import `in`.farmerbook.app.data.photo.PhotoProcessor
import `in`.farmerbook.app.data.sync.LocalBiltiMeta
import `in`.farmerbook.app.domain.DefaultMasterLists
import `in`.farmerbook.app.domain.KharchaCalculator
import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.KharchaSummary
import `in`.farmerbook.app.domain.KharchaType
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.ui.components.DateFilterChipRow
import `in`.farmerbook.app.ui.components.EmptyStateCard
import `in`.farmerbook.app.ui.components.FarmerBookDatePickerDialog
import `in`.farmerbook.app.ui.components.IndianDateFormatter
import `in`.farmerbook.app.ui.components.SearchableNamePickerDialog
import `in`.farmerbook.app.ui.components.StatusTag
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import `in`.farmerbook.app.ui.viewmodel.DateFilterMode
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

@Composable
fun KharchaScreen(
    summary: KharchaSummary,
    trashEntries: List<KharchaEntry>,
    farms: List<String>,
    bhags: List<String>,
    selectedFarm: String?,
    dateMode: DateFilterMode,
    isRealSheetMode: Boolean,
    metaById: Map<String, LocalBiltiMeta>,
    today: LocalDate,
    onSelectDateMode: (DateFilterMode, LocalDate?, LocalDate?) -> Unit,
    onSelectFarm: (String?) -> Unit,
    onEditEntry: (KharchaEntry) -> Unit,
    onTrashEntry: (KharchaEntry) -> Unit,
    onRestoreEntry: (KharchaEntry) -> Unit,
    onOpenNewForm: () -> Unit,
    onSharePdf: () -> Unit = {},
) {
    val context = LocalContext.current
    val statusColors = FarmerBookThemeTokens.status
    var showTrash by remember { mutableStateOf(false) }
    var showCustomStart by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<KharchaEntry?>(null) }

    if (showCustomStart) {
        FarmerBookDatePickerDialog(
            initialDate = today,
            onDateSelected = { picked ->
                showCustomStart = false
                onSelectDateMode(DateFilterMode.CUSTOM, picked, picked)
            },
            onDismiss = { showCustomStart = false },
        )
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.kharcha_delete_title)) },
            text = { Text(stringResource(R.string.kharcha_delete_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        onTrashEntry(entry)
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("kharcha_confirm_delete_btn"),
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Hero Summary Card: Shesh = Parapti - Kharcha (Bikri separate!)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("kharcha_hero_card"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.kharcha_shesh),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = MathAndFormat.formatIndianRupees(summary.shesh),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (summary.shesh < BigDecimal.ZERO) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(
                                    text = stringResource(R.string.kharcha_total_parapti),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = MathAndFormat.formatIndianRupees(summary.totalParapti),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColors.ok,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = stringResource(R.string.kharcha_total_kharcha),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = MathAndFormat.formatIndianRupees(summary.totalKharcha),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.kharcha_bikri_separate_note),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                        if (summary.hasUnknownStockCost) {
                            Text(
                                text = stringResource(R.string.kharcha_unknown_stock_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColors.warning,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        OutlinedButton(
                            onClick = onSharePdf,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("kharcha_pdf_share_btn"),
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_pdf_share))
                        }
                    }
                }
            }

            // Date filter chips
            item {
                DateFilterChipRow(
                    selectedMode = dateMode,
                    includeAll = true,
                    onSelect = { mode -> onSelectDateMode(mode, null, null) },
                    onPickCustom = { showCustomStart = true },
                )
            }

            // Farm filter chips
            if (farms.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedFarm == null,
                            onClick = { onSelectFarm(null) },
                            label = { Text(stringResource(R.string.kharcha_filter_all)) },
                        )
                        farms.forEach { farm ->
                            val isSel = selectedFarm != null && NameNormalizer.isSameName(selectedFarm, farm)
                            FilterChip(
                                selected = isSel,
                                onClick = { onSelectFarm(if (isSel) null else farm) },
                                label = { Text(farm) },
                            )
                        }
                    }
                }
            }

            // Entries / Trash toggle
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showTrash,
                        onClick = { showTrash = false },
                        label = { Text(stringResource(R.string.kharcha_tab_entries)) },
                        modifier = Modifier.testTag("kharcha_tab_entries"),
                    )
                    FilterChip(
                        selected = showTrash,
                        onClick = { showTrash = true },
                        label = { Text(stringResource(R.string.kharcha_tab_trash, trashEntries.size)) },
                        modifier = Modifier.testTag("kharcha_tab_trash"),
                    )
                }
            }

            if (!showTrash) {
                if (summary.manualAndAutoRows.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = stringResource(R.string.kharcha_empty),
                            body = stringResource(R.string.kharcha_bikri_separate_note),
                            ctaText = stringResource(R.string.kharcha_form_new),
                            onCtaClick = onOpenNewForm,
                        )
                    }
                } else {
                    items(summary.manualAndAutoRows, key = { it.id }) { entry ->
                        KharchaRowCard(
                            entry = entry,
                            isRealSheetMode = isRealSheetMode,
                            meta = metaById[entry.id],
                            isTrashView = false,
                            onEdit = { onEditEntry(entry) },
                            onDelete = { pendingDelete = entry },
                            onRestore = {},
                            onOpenBillLink = { url ->
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            },
                        )
                    }
                }
            } else {
                if (trashEntries.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = stringResource(R.string.trash_empty),
                            body = stringResource(R.string.trash_note),
                        )
                    }
                } else {
                    items(trashEntries, key = { it.id }) { entry ->
                        KharchaRowCard(
                            entry = entry,
                            isRealSheetMode = isRealSheetMode,
                            meta = metaById[entry.id],
                            isTrashView = true,
                            onEdit = {},
                            onDelete = {},
                            onRestore = { onRestoreEntry(entry) },
                            onOpenBillLink = { url ->
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    // Keep unused reference clean if bhags is passed for parent convenience
    bhags.size
}

@Composable
private fun KharchaRowCard(
    entry: KharchaEntry,
    isRealSheetMode: Boolean,
    meta: LocalBiltiMeta?,
    isTrashView: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
    onOpenBillLink: (String) -> Unit,
) {
    val statusColors = FarmerBookThemeTokens.status
    val isParapti = entry.tarah == KharchaType.PARAPTI

    Card(
        modifier = Modifier.fillMaxWidth().testTag("kharcha_card_${entry.id}"),
        colors = CardDefaults.cardColors(
            containerColor = if (entry.isFromStock) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, statusColors.cardBorder),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (entry.isFromStock) Icons.Outlined.Inventory2 else Icons.AutoMirrored.Outlined.ReceiptLong,
                        contentDescription = null,
                        tint = if (isParapti) statusColors.ok else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = entry.bhag,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = (if (isParapti) "+ " else "- ") + MathAndFormat.formatIndianRupees(entry.rakam),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isParapti) statusColors.ok else MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${entry.dinak.format(IndianDateFormatter)} · ${entry.farm}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                StatusTag(
                    text = stringResource(if (isParapti) R.string.kharcha_type_parapti else R.string.kharcha_type_kharcha),
                    fg = if (isParapti) statusColors.ok else MaterialTheme.colorScheme.error,
                    bg = if (isParapti) statusColors.okContainer else MaterialTheme.colorScheme.errorContainer,
                )
                if (isRealSheetMode && !entry.isFromStock && meta != null && meta.syncStatus != SyncStatuses.SYNCED) {
                    StatusTag(
                        text = stringResource(
                            when (meta.syncStatus) {
                                SyncStatuses.CONFLICT -> R.string.sync_status_conflict
                                SyncStatuses.FAILED -> R.string.sync_status_failed
                                else -> R.string.sync_status_pending
                            }
                        ),
                        fg = statusColors.warning,
                        bg = statusColors.warningContainer,
                    )
                }
            }

            if (entry.vivaran.isNotBlank()) {
                Text(
                    text = entry.vivaran,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            if (entry.isFromStock) {
                Text(
                    text = stringResource(R.string.kharcha_stock_auto_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (entry.billLink.isNotBlank()) {
                            TextButton(
                                onClick = { onOpenBillLink(entry.billLink) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.kharcha_open_drive_bill))
                            }
                        } else if (meta != null && meta.photoUploadStatus == PhotoStatuses.PENDING) {
                            Text(
                                text = stringResource(R.string.photo_status_pending),
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColors.warning,
                            )
                        }
                    }

                    Row {
                        if (isTrashView) {
                            Button(
                                onClick = onRestore,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("restore_kharcha_${entry.id}"),
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_restore))
                            }
                        } else {
                            IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_kharcha_${entry.id}")) {
                                Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.action_edit))
                            }
                            IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_kharcha_${entry.id}")) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KharchaFormDialog(
    existing: KharchaEntry?,
    farms: List<String>,
    bhags: List<String>,
    isDemoMode: Boolean,
    today: LocalDate,
    onSave: (entry: KharchaEntry, billPhotoUri: Uri?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val statusColors = FarmerBookThemeTokens.status
    var tarah by remember(existing) { mutableStateOf(existing?.tarah ?: KharchaType.KHARCHA) }
    var dinak by remember(existing) { mutableStateOf(existing?.dinak ?: today) }
    var farm by remember(existing) { mutableStateOf(existing?.farm ?: farms.firstOrNull().orEmpty()) }
    var bhag by remember(existing) { mutableStateOf(existing?.bhag ?: bhags.firstOrNull() ?: DefaultMasterLists.initialKharchaBhag.first()) }
    var vivaran by remember(existing) { mutableStateOf(existing?.vivaran.orEmpty()) }
    var rakamText by remember(existing) { mutableStateOf(existing?.rakam?.toPlainString().orEmpty()) }
    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var errorMsg by remember { mutableStateOf<Int?>(null) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showFarmPicker by remember { mutableStateOf(false) }
    var showBhagPicker by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) pickedPhotoUri = uri }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success -> if (success) pickedPhotoUri = pendingCameraUri }

    if (showDatePicker) {
        FarmerBookDatePickerDialog(
            initialDate = dinak,
            onDateSelected = { dinak = it; showDatePicker = false },
            onDismiss = { showDatePicker = false },
        )
    }
    if (showFarmPicker) {
        SearchableNamePickerDialog(
            title = stringResource(R.string.form_farm),
            existingItems = farms,
            onSelect = { farm = it; showFarmPicker = false },
            onDismiss = { showFarmPicker = false },
        )
    }
    if (showBhagPicker) {
        SearchableNamePickerDialog(
            title = stringResource(R.string.kharcha_field_bhag),
            existingItems = (bhags + DefaultMasterLists.initialKharchaBhag).distinctBy { NameNormalizer.normalizeKey(it) },
            onSelect = { bhag = it; showBhagPicker = false },
            onDismiss = { showBhagPicker = false },
        )
    }

    val showDawaDoubleCountWarning = tarah == KharchaType.KHARCHA && KharchaCalculator.isDawaKhadBhag(bhag)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.kharcha_form_new else R.string.kharcha_form_edit)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Tarah toggle
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = tarah == KharchaType.KHARCHA,
                        onClick = { tarah = KharchaType.KHARCHA },
                        label = { Text(stringResource(R.string.kharcha_type_kharcha)) },
                        modifier = Modifier.testTag("kharcha_type_kharcha_chip"),
                    )
                    FilterChip(
                        selected = tarah == KharchaType.PARAPTI,
                        onClick = { tarah = KharchaType.PARAPTI },
                        label = { Text(stringResource(R.string.kharcha_type_parapti)) },
                        modifier = Modifier.testTag("kharcha_type_parapti_chip"),
                    )
                }

                // Date
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("${stringResource(R.string.form_date)}: ${dinak.format(IndianDateFormatter)}")
                }

                // Farm picker
                OutlinedTextField(
                    value = farm,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.form_farm)) },
                    modifier = Modifier.fillMaxWidth().clickable { showFarmPicker = true },
                    enabled = false,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        disabledTextColor = MaterialTheme.colorScheme.onSurface,
                        disabledBorderColor = MaterialTheme.colorScheme.outline,
                        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )

                // Bhag picker
                OutlinedTextField(
                    value = bhag,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.kharcha_field_bhag)) },
                    modifier = Modifier.fillMaxWidth().clickable { showBhagPicker = true },
                    enabled = false,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        disabledTextColor = MaterialTheme.colorScheme.onSurface,
                        disabledBorderColor = MaterialTheme.colorScheme.outline,
                        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )

                // Double-count warning for Dawa aur Khad
                if (showDawaDoubleCountWarning) {
                    Surface(
                        color = statusColors.warningContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth().testTag("kharcha_dawa_warning"),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = statusColors.warning, modifier = Modifier.size(18.dp))
                            Text(
                                text = stringResource(R.string.warning_dawa_stock_auto),
                                style = MaterialTheme.typography.labelMedium,
                                color = statusColors.warning,
                            )
                        }
                    }
                }

                // Rakam
                OutlinedTextField(
                    value = rakamText,
                    onValueChange = { rakamText = it; errorMsg = null },
                    label = { Text(stringResource(R.string.kharcha_field_rakam)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("kharcha_rakam_input"),
                )

                // Vivaran
                OutlinedTextField(
                    value = vivaran,
                    onValueChange = { vivaran = it },
                    label = { Text(stringResource(R.string.kharcha_field_vivaran)) },
                    modifier = Modifier.fillMaxWidth().testTag("kharcha_vivaran_input"),
                )

                // Optional Bill Photo (Real Sheet mode only uses Drive upload)
                if (!isDemoMode) {
                    Text(
                        text = stringResource(R.string.kharcha_bill_photo),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.photo_pick_gallery))
                        }
                        OutlinedButton(
                            onClick = {
                                val (_, uri) = PhotoProcessor.createCameraCaptureUri(context, existing?.id ?: "new_bill")
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.photo_take_camera))
                        }
                    }
                    if (pickedPhotoUri != null) {
                        Text(
                            text = stringResource(R.string.photo_status_pending),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColors.ok,
                        )
                    }
                }

                if (errorMsg != null) {
                    Text(
                        text = stringResource(errorMsg!!),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = rakamText.trim().replace(",", "").toBigDecimalOrNull()
                    if (farm.isBlank() || bhag.isBlank() || amount == null || amount <= BigDecimal.ZERO) {
                        errorMsg = R.string.kharcha_error_required
                        return@Button
                    }
                    val entry = KharchaEntry(
                        id = existing?.id ?: "kh-${UUID.randomUUID().toString().take(8)}",
                        dinak = dinak,
                        farm = farm.trim(),
                        tarah = tarah,
                        bhag = bhag.trim(),
                        vivaran = vivaran.trim(),
                        rakam = amount,
                        billLink = existing?.billLink.orEmpty(),
                        haalat = existing?.haalat ?: RecordStatus.CHALU,
                        rev = existing?.rev ?: 1,
                        isFromStock = false,
                    )
                    onSave(entry, pickedPhotoUri)
                },
                modifier = Modifier.testTag("kharcha_save_btn"),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
