package `in`.farmerbook.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.CurrencyRupee
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import `in`.farmerbook.app.R
import `in`.farmerbook.app.data.local.PhotoStatuses
import `in`.farmerbook.app.data.local.SyncStatuses
import `in`.farmerbook.app.data.photo.PhotoProcessor
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiCalculator
import `in`.farmerbook.app.domain.LineType
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RateUnit
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.ui.components.DemoBadge
import `in`.farmerbook.app.ui.components.IndianDateFormatter
import `in`.farmerbook.app.ui.components.StatusTag
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import java.io.File
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BiltiDetailScreen(
    bilti: Bilti,
    isDemoMode: Boolean,
    syncStatus: String = SyncStatuses.SYNCED,
    localPhotoPath: String = "",
    photoUploadStatus: String = PhotoStatuses.NONE,
    onAttachPhoto: ((Uri) -> Unit)? = null,
    onRetrySync: (() -> Unit)? = null,
    onReviewConflict: (() -> Unit)? = null,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleteToTrash: () -> Unit,
    onSharePdf: () -> Unit = {},
    onPrintPdf: () -> Unit = {},
    onSaveFilledAmounts: (Map<String, Pair<BigDecimal?, BigDecimal?>>) -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val summary = remember(bilti) { BiltiCalculator.summarizeBilti(bilti) }
    val statusColors = FarmerBookThemeTokens.status
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showFillAmountDialog by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onAttachPhoto?.invoke(uri)
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { ok ->
        val uri = pendingCameraUri
        if (ok && uri != null) onAttachPhoto?.invoke(uri)
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.detail_delete_title)) },
            text = { Text(stringResource(R.string.detail_delete_body)) },
            confirmButton = {
                Button(onClick = {
                    showDeleteDialog = false
                    onDeleteToTrash()
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (showFillAmountDialog) {
        FillAmountDialog(
            bilti = bilti,
            onDismiss = { showFillAmountDialog = false },
            onSave = { map ->
                showFillAmountDialog = false
                onSaveFilledAmounts(map)
            },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.detail_title))
                        if (isDemoMode) DemoBadge() else SheetBadge()
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    IconButton(onClick = onEdit, modifier = Modifier.testTag("detail_edit_btn")) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
                    }
                    IconButton(onClick = { showDeleteDialog = true }, modifier = Modifier.testTag("detail_delete_btn")) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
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
                // Real-mode sync status chip
                if (!isDemoMode) {
                    val (labelRes, fg, bg) = when (syncStatus) {
                        SyncStatuses.PENDING -> Triple(R.string.sync_status_pending, statusColors.warning, statusColors.warningContainer)
                        SyncStatuses.FAILED -> Triple(R.string.sync_status_failed, statusColors.due, statusColors.dueContainer)
                        SyncStatuses.CONFLICT -> Triple(R.string.sync_status_conflict, statusColors.due, statusColors.dueContainer)
                        else -> Triple(R.string.sync_status_synced, statusColors.ok, statusColors.okContainer)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusTag(
                            text = stringResource(labelRes),
                            fg = fg,
                            bg = bg,
                        )
                        if (syncStatus == SyncStatuses.CONFLICT && onReviewConflict != null) {
                            TextButton(
                                onClick = onReviewConflict,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("detail_review_conflict_btn"),
                            ) {
                                Text(stringResource(R.string.sync_action_review_conflict))
                            }
                        } else if ((syncStatus == SyncStatuses.FAILED || syncStatus == SyncStatuses.PENDING) && onRetrySync != null) {
                            TextButton(
                                onClick = onRetrySync,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("detail_retry_sync_btn"),
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.sync_action_sync_now))
                            }
                        }
                    }
                }

                // Header card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MetaRow(stringResource(R.string.detail_party), bilti.party)
                        MetaRow(stringResource(R.string.detail_farm), bilti.farm)
                        MetaRow(stringResource(R.string.detail_date), bilti.dinak.format(IndianDateFormatter))
                        MetaRow(
                            stringResource(R.string.detail_bilti_no),
                            bilti.biltiNo.ifBlank { stringResource(R.string.bikri_no_bilti_no) },
                        )
                        if (bilti.grahak.isNotBlank()) MetaRow(stringResource(R.string.detail_grahak), bilti.grahak)
                        if (bilti.note.isNotBlank()) MetaRow(stringResource(R.string.detail_note), bilti.note)
                    }
                }

                // Crop cards with every Variety & Chhat line visible ONLY inside Bilti Detail
                val activeLines = bilti.lines.filter { it.haalat == RecordStatus.CHALU }
                summary.maalSummaries.forEach { maal ->
                    val linesForMaal = activeLines.filter { NameNormalizer.normalizeKey(it.maal) == maal.maalKey }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = maal.maalDisplay,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = MathAndFormat.formatIndianRupees(maal.totalRakam),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Text(
                                text = stringResource(R.string.detail_maal_rate, MathAndFormat.formatRateOrDash(maal.rateExcludingChhat)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            HorizontalDivider(color = statusColors.cardBorder)
                            linesForMaal.forEach { line ->
                                val unitLabel = if (line.rateUnit == RateUnit.KG) stringResource(R.string.form_rate_per_kg)
                                else stringResource(R.string.form_rate_per_peti)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (line.prakar == LineType.CHHAT) {
                                                StatusTag(
                                                    text = stringResource(R.string.detail_chhat_tag),
                                                    fg = statusColors.warning,
                                                    bg = statusColors.warningContainer,
                                                )
                                            } else {
                                                Text(
                                                    text = line.variety.ifBlank { stringResource(R.string.detail_variety_tag) },
                                                    style = MaterialTheme.typography.titleMedium,
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${line.peti?.let { MathAndFormat.formatIndianNumber(it) } ?: "-"} peti · ${line.wajan?.let { MathAndFormat.formatIndianNumber(it) } ?: "-"} kg · ${MathAndFormat.formatRateOrDash(line.rate)} $unitLabel",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = line.rakam?.let { MathAndFormat.formatIndianRupees(it) }
                                            ?: stringResource(R.string.detail_line_amount_pending),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (line.rakam == null) statusColors.due else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                // Grand Totals card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MetaRow(stringResource(R.string.detail_total_peti), MathAndFormat.formatIndianNumber(summary.totalPeti))
                        MetaRow(stringResource(R.string.detail_total_weight), "${MathAndFormat.formatIndianNumber(summary.totalWajan)} kg")
                        MetaRow(stringResource(R.string.detail_total_amount), MathAndFormat.formatIndianRupees(summary.totalRakam), bold = true)
                        MetaRow(stringResource(R.string.detail_received), MathAndFormat.formatIndianRupees(summary.parapat))
                        HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
                        MetaRow(
                            label = if (summary.isAdvance) stringResource(R.string.detail_balance_advance)
                            else stringResource(R.string.detail_balance_due),
                            value = MathAndFormat.formatIndianRupees(summary.baaki.abs()),
                            bold = true,
                        )
                    }
                }

                // Photo card in Real Sheet mode
                if (!isDemoMode) {
                    val localFile = remember(localPhotoPath) {
                        localPhotoPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("detail_photo_card"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.photo_section_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                when (photoUploadStatus) {
                                    PhotoStatuses.PENDING -> StatusTag(
                                        text = stringResource(R.string.photo_status_pending),
                                        fg = statusColors.warning,
                                        bg = statusColors.warningContainer,
                                    )
                                    PhotoStatuses.FAILED -> StatusTag(
                                        text = stringResource(R.string.photo_status_failed),
                                        fg = statusColors.due,
                                        bg = statusColors.dueContainer,
                                    )
                                    PhotoStatuses.UPLOADED -> StatusTag(
                                        text = stringResource(R.string.photo_status_uploaded),
                                        fg = statusColors.ok,
                                        bg = statusColors.okContainer,
                                    )
                                }
                            }
                            if (localFile != null) {
                                AsyncImage(
                                    model = localFile,
                                    contentDescription = stringResource(R.string.photo_preview_cd),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                )
                            }
                            if (bilti.photoLink.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(bilti.photoLink)))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("detail_open_drive_photo_btn"),
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.photo_open_drive))
                                }
                            }
                            if (onAttachPhoto != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            galleryLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail_photo_gallery_btn"),
                                    ) {
                                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.photo_pick_gallery), maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val (_, uri) = PhotoProcessor.createCameraCaptureUri(context, bilti.biltiId)
                                            pendingCameraUri = uri
                                            cameraLauncher.launch(uri)
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail_photo_camera_btn"),
                                    ) {
                                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.photo_take_camera), maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                // Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (summary.pendingAmountLineCount > 0) {
                        Button(
                            onClick = { showFillAmountDialog = true },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail_fill_amount_btn"),
                        ) {
                            Icon(Icons.Outlined.CurrencyRupee, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_fill_amount))
                        }
                    }
                    OutlinedButton(
                        onClick = onEdit,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_edit))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onSharePdf,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail_pdf_share_btn"),
                    ) {
                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_pdf_share))
                    }
                    OutlinedButton(
                        onClick = onPrintPdf,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail_pdf_print_btn"),
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_pdf_print))
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaRow(label: String, value: String, bold: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold,
        )
    }
}

@Composable
private fun FillAmountDialog(
    bilti: Bilti,
    onDismiss: () -> Unit,
    onSave: (Map<String, Pair<BigDecimal?, BigDecimal?>>) -> Unit,
) {
    val activeLines = remember(bilti) { bilti.lines.filter { it.haalat == RecordStatus.CHALU } }
    val rateInputs = remember {
        mutableStateMapOf<String, String>().apply {
            activeLines.forEach { put(it.lineId, it.rate?.stripTrailingZeros()?.toPlainString() ?: "") }
        }
    }
    val rakamInputs = remember {
        mutableStateMapOf<String, String>().apply {
            activeLines.forEach { put(it.lineId, it.rakam?.stripTrailingZeros()?.toPlainString() ?: "") }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.detail_fill_amount_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                activeLines.forEach { line ->
                    val label = if (line.prakar == LineType.CHHAT) {
                        "${line.maal} (${stringResource(R.string.detail_chhat_tag)})"
                    } else {
                        "${line.maal} ${line.variety}".trim()
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = rateInputs[line.lineId] ?: "",
                                onValueChange = { txt ->
                                    rateInputs[line.lineId] = txt
                                    val r = MathAndFormat.parseExpression(txt)
                                    val qty = if (line.rateUnit == RateUnit.KG) line.wajan else line.peti
                                    if (r != null && qty != null && qty > BigDecimal.ZERO) {
                                        rakamInputs[line.lineId] = MathAndFormat.roundMoney(r.multiply(qty))
                                            .stripTrailingZeros().toPlainString()
                                    }
                                },
                                label = { Text(stringResource(R.string.form_rate)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = rakamInputs[line.lineId] ?: "",
                                onValueChange = { txt ->
                                    rakamInputs[line.lineId] = txt
                                    val amt = MathAndFormat.parseExpression(txt)
                                    val derived = BiltiCalculator.calculateRateFromRakam(
                                        line.peti, line.wajan, amt, line.rateUnit
                                    )
                                    if (derived != null) {
                                        rateInputs[line.lineId] = derived.stripTrailingZeros().toPlainString()
                                    }
                                },
                                label = { Text(stringResource(R.string.form_rakam)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val map = activeLines.associate { line ->
                    val r = MathAndFormat.parseExpression(rateInputs[line.lineId])
                    val amt = MathAndFormat.parseExpression(rakamInputs[line.lineId])
                    line.lineId to (r to amt)
                }
                onSave(map)
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
