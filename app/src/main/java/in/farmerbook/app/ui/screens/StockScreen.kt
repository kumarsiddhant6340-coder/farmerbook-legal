package `in`.farmerbook.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import `in`.farmerbook.app.R
import `in`.farmerbook.app.data.local.SyncStatuses
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.StockBalance
import `in`.farmerbook.app.domain.StockEntry
import `in`.farmerbook.app.domain.StockFifoCalculator
import `in`.farmerbook.app.domain.StockHealth
import `in`.farmerbook.app.domain.StockType
import `in`.farmerbook.app.domain.StockUnit
import `in`.farmerbook.app.ui.components.EmptyStateCard
import `in`.farmerbook.app.ui.components.FarmerBookDatePickerDialog
import `in`.farmerbook.app.ui.components.IndianDateFormatter
import `in`.farmerbook.app.ui.components.SearchableNamePickerDialog
import `in`.farmerbook.app.ui.components.StatusTag
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

@Composable
fun StockScreen(
    balances: List<StockBalance>,
    activeHistory: List<StockEntry>,
    trashHistory: List<StockEntry>,
    farms: List<String>,
    isRealSheetMode: Boolean,
    syncStatusById: Map<String, String>,
    onEditEntry: (StockEntry) -> Unit,
    onTrashEntry: (StockEntry) -> Unit,
    onRestoreEntry: (StockEntry) -> Unit,
    onSaveThreshold: (groupKey: String, thresholdBaseQty: BigDecimal, unit: StockUnit) -> Unit,
    onOpenNewForm: () -> Unit,
    onSharePdf: (List<StockBalance>) -> Unit = {},
) {
    val statusColors = FarmerBookThemeTokens.status
    var healthFilter by remember { mutableStateOf<StockHealth?>(null) }
    var farmFilter by remember { mutableStateOf<String?>(null) }
    var showTrash by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<StockEntry?>(null) }
    var thresholdTarget by remember { mutableStateOf<StockBalance?>(null) }

    val filteredBalances = remember(balances, healthFilter, farmFilter) {
        balances.filter { bal ->
            (healthFilter == null || bal.health == healthFilter) &&
                (farmFilter == null || NameNormalizer.isSameName(bal.farmDisplay, farmFilter!!))
        }
    }
    val filteredHistory = remember(activeHistory, farmFilter) {
        if (farmFilter == null) activeHistory
        else activeHistory.filter { NameNormalizer.isSameName(it.farm, farmFilter!!) }
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.stock_delete_title)) },
            text = { Text(stringResource(R.string.stock_delete_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        onTrashEntry(entry)
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("stock_confirm_delete_btn"),
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    thresholdTarget?.let { bal ->
        StockThresholdDialog(
            balance = bal,
            onSave = { qty ->
                val baseQty = StockFifoCalculator.toBaseQty(qty, bal.displayUnit)
                val key = StockFifoCalculator.groupKey(bal.farmDisplay, bal.naamDisplay, bal.unitFamily)
                onSaveThreshold(key, baseQty, bal.displayUnit)
                thresholdTarget = null
            },
            onDismiss = { thresholdTarget = null },
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Health filter chips: Sab / KHATAM / KAM / THEEK
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = healthFilter == null,
                        onClick = { healthFilter = null },
                        label = { Text("${stringResource(R.string.stock_tab_all)} (${balances.size})") },
                    )
                    FilterChip(
                        selected = healthFilter == StockHealth.KHATAM,
                        onClick = { healthFilter = if (healthFilter == StockHealth.KHATAM) null else StockHealth.KHATAM },
                        label = { Text("${stringResource(R.string.stock_health_khatam)} (${balances.count { it.health == StockHealth.KHATAM }})") },
                        modifier = Modifier.testTag("stock_chip_khatam"),
                    )
                    FilterChip(
                        selected = healthFilter == StockHealth.KAM,
                        onClick = { healthFilter = if (healthFilter == StockHealth.KAM) null else StockHealth.KAM },
                        label = { Text("${stringResource(R.string.stock_health_kam)} (${balances.count { it.health == StockHealth.KAM }})") },
                        modifier = Modifier.testTag("stock_chip_kam"),
                    )
                    FilterChip(
                        selected = healthFilter == StockHealth.THEEK,
                        onClick = { healthFilter = if (healthFilter == StockHealth.THEEK) null else StockHealth.THEEK },
                        label = { Text("${stringResource(R.string.stock_health_theek)} (${balances.count { it.health == StockHealth.THEEK }})") },
                        modifier = Modifier.testTag("stock_chip_theek"),
                    )
                }
            }

            // Farm filter chips
            if (farms.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = farmFilter == null,
                            onClick = { farmFilter = null },
                            label = { Text(stringResource(R.string.kharcha_filter_all)) },
                        )
                        farms.forEach { farm ->
                            val isSel = farmFilter != null && NameNormalizer.isSameName(farmFilter!!, farm)
                            FilterChip(
                                selected = isSel,
                                onClick = { farmFilter = if (isSel) null else farm },
                                label = { Text(farm) },
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.stock_section_balance),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = { onSharePdf(filteredBalances) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("stock_pdf_share_btn"),
                    ) {
                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_pdf_share))
                    }
                }
            }

            if (filteredBalances.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = stringResource(R.string.stock_empty),
                        body = stringResource(R.string.stock_unit_note),
                        ctaText = stringResource(R.string.stock_form_new),
                        onCtaClick = onOpenNewForm,
                    )
                }
            } else {
                items(
                    filteredBalances,
                    key = { "${it.farmKey}|${it.naamKey}|${it.unitFamily.name}" },
                ) { bal ->
                    StockBalanceCard(
                        balance = bal,
                        onSetLimit = { thresholdTarget = bal },
                    )
                }
            }

            // History header + trash toggle
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.stock_section_history),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !showTrash,
                            onClick = { showTrash = false },
                            label = { Text(stringResource(R.string.stock_tab_all)) },
                        )
                        FilterChip(
                            selected = showTrash,
                            onClick = { showTrash = true },
                            label = { Text(stringResource(R.string.kharcha_tab_trash, trashHistory.size)) },
                        )
                    }
                }
            }

            val listToShow = if (showTrash) trashHistory else filteredHistory
            items(listToShow, key = { it.id }) { entry ->
                StockHistoryCard(
                    entry = entry,
                    isRealSheetMode = isRealSheetMode,
                    syncStatus = syncStatusById[entry.id] ?: SyncStatuses.SYNCED,
                    isTrashView = showTrash,
                    onEdit = { onEditEntry(entry) },
                    onDelete = { pendingDelete = entry },
                    onRestore = { onRestoreEntry(entry) },
                )
            }
        }
    }
    // Keep unused color token clean
    statusColors.cardBorder
}

@Composable
private fun StockBalanceCard(
    balance: StockBalance,
    onSetLimit: () -> Unit,
) {
    val statusColors = FarmerBookThemeTokens.status
    val unknownText = stringResource(R.string.stock_rate_unknown)
    val (healthTextRes, healthFg, healthBg) = when (balance.health) {
        StockHealth.KHATAM -> Triple(R.string.stock_health_khatam, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer)
        StockHealth.KAM -> Triple(R.string.stock_health_kam, statusColors.warning, statusColors.warningContainer)
        StockHealth.THEEK -> Triple(R.string.stock_health_theek, statusColors.ok, statusColors.okContainer)
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag("stock_bal_${balance.naamKey}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColors.cardBorder),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(balance.naamDisplay, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(balance.farmDisplay, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusTag(text = stringResource(healthTextRes), fg = healthFg, bg = healthBg)
            }

            if (balance.isNegative) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Text(
                            text = stringResource(R.string.stock_negative_warning),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCol(stringResource(R.string.stock_label_aaya), "${balance.aayaQty.stripTrailingZeros().toPlainString()} ${balance.displayUnit.code}")
                MetricCol(stringResource(R.string.stock_label_laga), "${balance.lagaQty.stripTrailingZeros().toPlainString()} ${balance.displayUnit.code}")
                MetricCol(
                    label = stringResource(R.string.stock_label_bacha),
                    value = "${balance.bachaQty.stripTrailingZeros().toPlainString()} ${balance.displayUnit.code}",
                    highlight = if (balance.isNegative) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCol(
                    stringResource(R.string.stock_label_laga_cost),
                    balance.lagaValue?.let { MathAndFormat.formatIndianRupees(it) } ?: unknownText,
                )
                MetricCol(
                    stringResource(R.string.stock_label_bacha_value),
                    balance.bachaValue?.let { MathAndFormat.formatIndianRupees(it) } ?: unknownText,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (balance.lowStockThresholdBase != null) {
                    val limitDisplay = StockFifoCalculator.fromBaseQty(balance.lowStockThresholdBase, balance.displayUnit)
                    Text(
                        text = stringResource(R.string.stock_limit_current, limitDisplay.toPlainString(), balance.displayUnit.code),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
                TextButton(
                    onClick = onSetLimit,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("stock_limit_btn_${balance.naamKey}"),
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.stock_set_limit))
                }
            }
        }
    }
}

@Composable
private fun MetricCol(
    label: String,
    value: String,
    highlight: androidx.compose.ui.graphics.Color? = null,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = highlight ?: MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun StockHistoryCard(
    entry: StockEntry,
    isRealSheetMode: Boolean,
    syncStatus: String,
    isTrashView: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
) {
    val statusColors = FarmerBookThemeTokens.status
    val isAaya = entry.tarah == StockType.AAYA
    val rateLabel = if (isAaya) {
        entry.rate?.let { "@ ${MathAndFormat.formatIndianRupees(it)}/${entry.unit.code}" }
            ?: "@ ${stringResource(R.string.stock_rate_unknown)}"
    } else ""

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColors.cardBorder),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusTag(
                        text = entry.tarah.name,
                        fg = if (isAaya) statusColors.ok else MaterialTheme.colorScheme.primary,
                        bg = if (isAaya) statusColors.okContainer else MaterialTheme.colorScheme.primaryContainer,
                    )
                    Text(entry.naam, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (isRealSheetMode && syncStatus != SyncStatuses.SYNCED) {
                        StatusTag(
                            text = stringResource(
                                when (syncStatus) {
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
                Text(
                    text = "${entry.dinak.format(IndianDateFormatter)} · ${entry.farm} · ${entry.matra.stripTrailingZeros().toPlainString()} ${entry.unit.code} $rateLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (entry.vivaran.isNotBlank()) {
                    Text(entry.vivaran, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (isTrashView) {
                Button(onClick = onRestore, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_restore))
                }
            } else {
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.action_edit))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                    }
                }
            }
        }
    }
}

@Composable
private fun StockThresholdDialog(
    balance: StockBalance,
    onSave: (BigDecimal) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = balance.lowStockThresholdBase?.let {
        StockFifoCalculator.fromBaseQty(it, balance.displayUnit).toPlainString()
    }.orEmpty()
    var text by remember(balance) { mutableStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stock_limit_dialog_title, balance.naamDisplay)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.stock_limit_hint, balance.displayUnit.code),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    suffix = { Text(balance.displayUnit.code) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("stock_limit_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val v = text.trim().toBigDecimalOrNull() ?: return@Button
                    if (v >= BigDecimal.ZERO) onSave(v)
                },
                modifier = Modifier.testTag("stock_limit_save_btn"),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StockFormDialog(
    existing: StockEntry?,
    allStocks: List<StockEntry>,
    farms: List<String>,
    today: LocalDate,
    onSave: (StockEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    var tarah by remember(existing) { mutableStateOf(existing?.tarah ?: StockType.AAYA) }
    var dinak by remember(existing) { mutableStateOf(existing?.dinak ?: today) }
    var farm by remember(existing) { mutableStateOf(existing?.farm ?: farms.firstOrNull().orEmpty()) }
    var naam by remember(existing) { mutableStateOf(existing?.naam.orEmpty()) }
    var matraText by remember(existing) { mutableStateOf(existing?.matra?.toPlainString().orEmpty()) }
    var unit by remember(existing) { mutableStateOf(existing?.unit ?: StockUnit.KG) }
    var rateText by remember(existing) { mutableStateOf(existing?.rate?.toPlainString().orEmpty()) }
    var vivaran by remember(existing) { mutableStateOf(existing?.vivaran.orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showFarmPicker by remember { mutableStateOf(false) }
    var showNaamPicker by remember { mutableStateOf(false) }

    val existingNames = remember(allStocks) {
        allStocks.map { it.naam }.distinctBy { NameNormalizer.normalizeKey(it) }
    }

    val requiredError = stringResource(R.string.stock_error_required)
    val unitMismatchError = stringResource(R.string.stock_error_unit_mismatch)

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
    if (showNaamPicker) {
        SearchableNamePickerDialog(
            title = stringResource(R.string.stock_field_naam),
            existingItems = existingNames,
            onSelect = { naam = it; showNaamPicker = false },
            onDismiss = { showNaamPicker = false },
        )
    }

    // Live check insufficient stock when LAGA
    val parsedMatra = matraText.trim().replace(",", "").toBigDecimalOrNull()
    val liveValidation = remember(tarah, farm, naam, unit, parsedMatra, allStocks, existing) {
        if (tarah == StockType.LAGA && farm.isNotBlank() && naam.isNotBlank() && parsedMatra != null && parsedMatra > BigDecimal.ZERO) {
            val candidate = StockEntry("tmp", dinak, farm, naam, tarah, parsedMatra, unit)
            StockFifoCalculator.validateNewLaga(allStocks, candidate, excludeEntryId = existing?.id)
        } else null
    }

    val insufficientMsg = if (liveValidation != null && !liveValidation.isAllowed) {
        stringResource(
            R.string.stock_error_insufficient,
            "${liveValidation.availableDisplayQty.toPlainString()} ${liveValidation.displayUnit.code}",
        )
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.stock_form_new else R.string.stock_form_edit)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = tarah == StockType.AAYA,
                        onClick = { tarah = StockType.AAYA; errorText = null },
                        label = { Text(stringResource(R.string.stock_type_aaya)) },
                        modifier = Modifier.testTag("stock_type_aaya_chip"),
                    )
                    FilterChip(
                        selected = tarah == StockType.LAGA,
                        onClick = { tarah = StockType.LAGA; errorText = null },
                        label = { Text(stringResource(R.string.stock_type_laga)) },
                        modifier = Modifier.testTag("stock_type_laga_chip"),
                    )
                }

                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("${stringResource(R.string.form_date)}: ${dinak.format(IndianDateFormatter)}")
                }

                OutlinedTextField(
                    value = farm,
                    onValueChange = {},
                    readOnly = true,
                    enabled = false,
                    label = { Text(stringResource(R.string.form_farm)) },
                    modifier = Modifier.fillMaxWidth().clickable { showFarmPicker = true },
                    colors = OutlinedTextFieldDefaults.colors(
                        disabledTextColor = MaterialTheme.colorScheme.onSurface,
                        disabledBorderColor = MaterialTheme.colorScheme.outline,
                        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )

                OutlinedTextField(
                    value = naam,
                    onValueChange = { naam = it; errorText = null },
                    label = { Text(stringResource(R.string.stock_field_naam)) },
                    trailingIcon = {
                        if (existingNames.isNotEmpty()) {
                            IconButton(onClick = { showNaamPicker = true }) {
                                Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.stock_field_naam))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("stock_naam_input"),
                )

                OutlinedTextField(
                    value = matraText,
                    onValueChange = { matraText = it; errorText = null },
                    label = { Text(stringResource(R.string.stock_field_matra)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("stock_matra_input"),
                )

                Text(stringResource(R.string.stock_field_unit), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StockUnit.entries.forEach { u ->
                        FilterChip(
                            selected = unit == u,
                            onClick = { unit = u; errorText = null },
                            label = { Text(u.code) },
                            modifier = Modifier.testTag("stock_unit_${u.code}"),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.stock_unit_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (tarah == StockType.AAYA) {
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { rateText = it },
                        label = { Text(stringResource(R.string.stock_field_rate)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("stock_rate_input"),
                    )
                }

                OutlinedTextField(
                    value = vivaran,
                    onValueChange = { vivaran = it },
                    label = { Text(stringResource(R.string.kharcha_field_vivaran)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (insufficientMsg != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth().testTag("stock_insufficient_banner"),
                    ) {
                        Text(
                            text = insufficientMsg,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                if (errorText != null) {
                    Text(errorText!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = matraText.trim().replace(",", "").toBigDecimalOrNull()
                    if (farm.isBlank() || naam.isBlank() || qty == null || qty <= BigDecimal.ZERO) {
                        errorText = requiredError
                        return@Button
                    }
                    // Block editing unit to incompatible family if existing stock exists for another family with exact same farm+name
                    val parsedRate = if (tarah == StockType.AAYA) {
                        rateText.trim().replace(",", "").takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()
                    } else null

                    val entry = StockEntry(
                        id = existing?.id ?: "st-${UUID.randomUUID().toString().take(8)}",
                        dinak = dinak,
                        farm = farm.trim(),
                        naam = naam.trim(),
                        tarah = tarah,
                        matra = qty,
                        unit = unit,
                        rate = parsedRate, // null stays null ("pata nahi"), NEVER 0
                        vivaran = vivaran.trim(),
                        haalat = existing?.haalat ?: RecordStatus.CHALU,
                        rev = existing?.rev ?: 1,
                    )
                    if (tarah == StockType.LAGA) {
                        val valRes = StockFifoCalculator.validateNewLaga(allStocks, entry, excludeEntryId = existing?.id)
                        if (!valRes.isAllowed) {
                            errorText = if (valRes.availableBaseQty.compareTo(BigDecimal.ZERO) == 0 &&
                                allStocks.any {
                                    it.haalat == RecordStatus.CHALU &&
                                        NameNormalizer.isSameName(it.farm, farm) &&
                                        NameNormalizer.isSameName(it.naam, naam) &&
                                        !StockFifoCalculator.canCombine(it.unit, unit)
                                }
                            ) {
                                unitMismatchError
                            } else {
                                insufficientMsg ?: requiredError
                            }
                            return@Button
                        }
                    }
                    onSave(entry)
                },
                modifier = Modifier.testTag("stock_save_btn"),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
