package `in`.farmerbook.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import `in`.farmerbook.app.R
import `in`.farmerbook.app.data.photo.PhotoProcessor
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiCalculator
import `in`.farmerbook.app.domain.BiltiLine
import `in`.farmerbook.app.domain.BiltiWarning
import `in`.farmerbook.app.domain.BiltiWarningType
import `in`.farmerbook.app.domain.LineType
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.RateUnit
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.ui.components.DemoBadge
import `in`.farmerbook.app.ui.components.FarmerBookDatePickerDialog
import `in`.farmerbook.app.ui.components.IndianDateFormatter
import `in`.farmerbook.app.ui.components.SearchableNamePickerDialog
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

private data class LineDraft(
    val lineId: String = UUID.randomUUID().toString(),
    val prakar: LineType = LineType.VARIETY,
    val variety: String = "",
    val petiText: String = "",
    val wajanText: String = "",
    val rateText: String = "",
    val rateUnit: RateUnit = if (prakar == LineType.CHHAT) RateUnit.PETI else RateUnit.KG,
    val rakamText: String = "",
    val rakamManuallyEdited: Boolean = false,
    val pendingSuggestedRakam: BigDecimal? = null,
)

private data class MaalCardDraft(
    val cardId: String = UUID.randomUUID().toString(),
    val maal: String = "",
    val showVarietyFields: Boolean = false,
    val varietyLines: List<LineDraft> = listOf(LineDraft(prakar = LineType.VARIETY, rateUnit = RateUnit.KG)),
    val chhatEnabled: Boolean = false,
    val chhatLine: LineDraft = LineDraft(prakar = LineType.CHHAT, rateUnit = RateUnit.PETI),
)

private sealed class PickerTarget {
    data object Party : PickerTarget()
    data object Farm : PickerTarget()
    data class Maal(val cardIdx: Int) : PickerTarget()
    data class Variety(val cardIdx: Int, val lineIdx: Int) : PickerTarget()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BiltiFormScreen(
    existingBilti: Bilti?,
    allBiltis: List<Bilti>,
    parties: List<String>,
    farms: List<String>,
    maals: List<String>,
    varietiesByMaal: Map<String, List<String>>,
    isDemoMode: Boolean,
    existingLocalPhotoPath: String = "",
    savedDraftJson: String?,
    onSaveDraft: (String?) -> Unit,
    onOpenExistingDuplicate: (String) -> Unit,
    onSave: (Bilti) -> Unit,
    onSaveWithPhoto: ((Bilti, Uri?) -> Unit)? = null,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val isEdit = existingBilti != null
    val today = remember { LocalDate.now() }
    val statusColors = FarmerBookThemeTokens.status
    val stableBiltiId = remember(existingBilti?.biltiId) { existingBilti?.biltiId ?: UUID.randomUUID().toString() }

    var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var photoCleared by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            selectedPhotoUri = uri
            photoCleared = false
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        if (success && pendingCameraUri != null) {
            selectedPhotoUri = pendingCameraUri
            photoCleared = false
        }
    }

    val dispatchSave: (Bilti) -> Unit = { built ->
        if (onSaveWithPhoto != null) onSaveWithPhoto(built, selectedPhotoUri)
        else onSave(built)
    }

    var dinak by remember { mutableStateOf(existingBilti?.dinak ?: today) }
    var party by remember { mutableStateOf(existingBilti?.party ?: "") }
    var farm by remember { mutableStateOf(existingBilti?.farm ?: "") }
    var grahak by remember { mutableStateOf(existingBilti?.grahak ?: "") }
    var biltiNo by remember { mutableStateOf(existingBilti?.biltiNo ?: "") }
    var note by remember { mutableStateOf(existingBilti?.note ?: "") }
    var parapatText by remember { mutableStateOf(existingBilti?.parapat?.stripTrailingZeros()?.toPlainString() ?: "") }
    var showMoreHeaderFields by remember {
        mutableStateOf(
            existingBilti != null &&
                (existingBilti.grahak.isNotBlank() || existingBilti.biltiNo.isNotBlank() || existingBilti.note.isNotBlank())
        )
    }

    val maalCards = remember {
        mutableStateListOf<MaalCardDraft>().apply {
            if (existingBilti != null && existingBilti.lines.isNotEmpty()) {
                val grouped = LinkedHashMap<String, MutableList<BiltiLine>>()
                existingBilti.lines.forEach { line ->
                    grouped.getOrPut(NameNormalizer.normalizeKey(line.maal)) { mutableListOf() }.add(line)
                }
                grouped.values.forEach { lines ->
                    val varieties = lines.filter { it.prakar == LineType.VARIETY }.map { it.toDraft() }
                    val chhat = lines.firstOrNull { it.prakar == LineType.CHHAT }
                    add(
                        MaalCardDraft(
                            maal = lines.first().maal,
                            showVarietyFields = varieties.size > 1 || varieties.any { it.variety.isNotBlank() },
                            varietyLines = varieties.ifEmpty { listOf(LineDraft(prakar = LineType.VARIETY, rateUnit = RateUnit.KG)) },
                            chhatEnabled = chhat != null,
                            chhatLine = chhat?.toDraft() ?: LineDraft(prakar = LineType.CHHAT, rateUnit = RateUnit.PETI),
                        )
                    )
                }
            } else {
                add(MaalCardDraft())
            }
        }
    }

    var draftRestoredNotice by remember { mutableStateOf(false) }

    // Restore saved draft for new entries only
    LaunchedEffect(Unit) {
        if (!isEdit && !savedDraftJson.isNullOrBlank()) {
            val restored = decodeDraft(savedDraftJson)
            if (restored != null) {
                dinak = restored.dinak
                party = restored.party
                farm = restored.farm
                grahak = restored.grahak
                biltiNo = restored.biltiNo
                note = restored.note
                parapatText = restored.parapatText
                showMoreHeaderFields = grahak.isNotBlank() || biltiNo.isNotBlank() || note.isNotBlank()
                if (restored.cards.isNotEmpty()) {
                    maalCards.clear()
                    maalCards.addAll(restored.cards)
                }
                draftRestoredNotice = true
            }
        }
    }

    // Persist draft automatically while typing a new entry
    LaunchedEffect(dinak, party, farm, grahak, biltiNo, note, parapatText, maalCards.toList()) {
        if (!isEdit) {
            val hasAnything = party.isNotBlank() || farm.isNotBlank() ||
                maalCards.any { it.maal.isNotBlank() || it.varietyLines.any { l -> l.petiText.isNotBlank() || l.wajanText.isNotBlank() || l.rateText.isNotBlank() || l.rakamText.isNotBlank() } }
            if (hasAnything) {
                onSaveDraft(encodeDraft(dinak, party, farm, grahak, biltiNo, note, parapatText, maalCards.toList()))
            }
        }
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var pickerTarget by remember { mutableStateOf<PickerTarget?>(null) }
    var chhatOffConfirmCardIdx by remember { mutableStateOf<Int?>(null) }
    var validationErrorRes by remember { mutableStateOf<Int?>(null) }
    var pendingSaveBilti by remember { mutableStateOf<Bilti?>(null) }
    var activeWarnings by remember { mutableStateOf<List<BiltiWarning>>(emptyList()) }
    var showEditConfirm by remember { mutableStateOf(false) }

    val previewBilti = remember(dinak, party, farm, grahak, biltiNo, note, parapatText, maalCards.toList()) {
        buildBiltiFromDraft(
            biltiId = stableBiltiId,
            dinak = dinak,
            party = party,
            farm = farm,
            grahak = grahak,
            biltiNo = biltiNo,
            note = note,
            parapatText = parapatText,
            cards = maalCards.toList(),
            baseRev = existingBilti?.rev ?: 1,
            photoLink = existingBilti?.photoLink.orEmpty(),
            haalat = existingBilti?.haalat ?: RecordStatus.CHALU,
        )
    }
    val previewSummary = remember(previewBilti) { BiltiCalculator.summarizeBilti(previewBilti) }

    if (showDatePicker) {
        FarmerBookDatePickerDialog(
            initialDate = dinak,
            onDateSelected = {
                dinak = it
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }

    when (val target = pickerTarget) {
        PickerTarget.Party -> SearchableNamePickerDialog(
            title = stringResource(R.string.form_party),
            existingItems = parties,
            onSelect = { party = it; pickerTarget = null },
            onDismiss = { pickerTarget = null },
        )
        PickerTarget.Farm -> SearchableNamePickerDialog(
            title = stringResource(R.string.form_farm),
            existingItems = farms,
            onSelect = { farm = it; pickerTarget = null },
            onDismiss = { pickerTarget = null },
        )
        is PickerTarget.Maal -> SearchableNamePickerDialog(
            title = stringResource(R.string.form_maal),
            existingItems = maals,
            onSelect = { chosen ->
                maalCards[target.cardIdx] = maalCards[target.cardIdx].copy(maal = chosen)
                pickerTarget = null
            },
            onDismiss = { pickerTarget = null },
        )
        is PickerTarget.Variety -> {
            val maalKey = NameNormalizer.normalizeKey(maalCards[target.cardIdx].maal)
            SearchableNamePickerDialog(
                title = stringResource(R.string.form_variety),
                existingItems = varietiesByMaal[maalKey].orEmpty(),
                allowBlank = true,
                onSelect = { chosen ->
                    val card = maalCards[target.cardIdx]
                    val newLines = card.varietyLines.toMutableList()
                    newLines[target.lineIdx] = newLines[target.lineIdx].copy(variety = chosen)
                    maalCards[target.cardIdx] = card.copy(varietyLines = newLines)
                    pickerTarget = null
                },
                onDismiss = { pickerTarget = null },
            )
        }
        null -> Unit
    }

    // Confirm turning OFF Chhat if data was entered
    if (chhatOffConfirmCardIdx != null) {
        val idx = chhatOffConfirmCardIdx!!
        AlertDialog(
            onDismissRequest = { chhatOffConfirmCardIdx = null },
            title = { Text(stringResource(R.string.form_chhat_off_title)) },
            text = { Text(stringResource(R.string.form_chhat_off_body)) },
            confirmButton = {
                Button(onClick = {
                    maalCards[idx] = maalCards[idx].copy(
                        chhatEnabled = false,
                        chhatLine = LineDraft(prakar = LineType.CHHAT, rateUnit = RateUnit.PETI),
                    )
                    chhatOffConfirmCardIdx = null
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { chhatOffConfirmCardIdx = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // Pre-save non-blocking warnings dialog
    if (activeWarnings.isNotEmpty() && pendingSaveBilti != null) {
        val dupWarning = activeWarnings.firstOrNull { it.type == BiltiWarningType.DUPLICATE_BILTI_NO_IN_FARM }
        AlertDialog(
            onDismissRequest = { activeWarnings = emptyList(); pendingSaveBilti = null },
            icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = statusColors.warning) },
            title = { Text(stringResource(R.string.warning_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    activeWarnings.forEach { w ->
                        val msg = when (w.type) {
                            BiltiWarningType.DUPLICATE_BILTI_NO_IN_FARM -> stringResource(R.string.warning_duplicate_bilti)
                            BiltiWarningType.RAKAM_EQUALS_WAJAN_OVER_100 -> stringResource(R.string.warning_rakam_eq_wajan)
                            BiltiWarningType.PARAPAT_GREATER_THAN_TOTAL -> stringResource(R.string.warning_parapat_gt_total)
                            BiltiWarningType.FUTURE_DATE -> stringResource(R.string.warning_future_date)
                            BiltiWarningType.OLDER_THAN_ONE_YEAR -> stringResource(R.string.warning_old_date)
                            BiltiWarningType.UNUSUAL_WEIGHT_OR_PETI_3X -> stringResource(R.string.warning_unusual_weight, w.detailMaal ?: "")
                        }
                        Text("• $msg", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val toSave = pendingSaveBilti!!
                    activeWarnings = emptyList()
                    if (isEdit) showEditConfirm = true else {
                        pendingSaveBilti = null
                        dispatchSave(toSave)
                    }
                }) { Text(stringResource(R.string.action_save_anyway)) }
            },
            dismissButton = {
                Row {
                    if (dupWarning?.existingBiltiId != null) {
                        TextButton(onClick = {
                            activeWarnings = emptyList()
                            pendingSaveBilti = null
                            onOpenExistingDuplicate(dupWarning.existingBiltiId)
                        }) { Text(stringResource(R.string.action_open_old)) }
                    }
                    TextButton(onClick = { activeWarnings = emptyList(); pendingSaveBilti = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            },
        )
    }

    // Edit confirmation ("Purana → Naya")
    if (showEditConfirm && existingBilti != null && pendingSaveBilti != null) {
        val oldSummary = remember(existingBilti) { BiltiCalculator.summarizeBilti(existingBilti) }
        val newSummary = remember(pendingSaveBilti) { BiltiCalculator.summarizeBilti(pendingSaveBilti!!) }
        AlertDialog(
            onDismissRequest = { showEditConfirm = false; pendingSaveBilti = null },
            title = { Text(stringResource(R.string.form_edit_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${stringResource(R.string.detail_total_peti)}: ${MathAndFormat.formatIndianNumber(oldSummary.totalPeti)} → ${MathAndFormat.formatIndianNumber(newSummary.totalPeti)}")
                    Text("${stringResource(R.string.detail_total_weight)}: ${MathAndFormat.formatIndianNumber(oldSummary.totalWajan)} kg → ${MathAndFormat.formatIndianNumber(newSummary.totalWajan)} kg")
                    Text(
                        "${stringResource(R.string.detail_total_amount)}: ${MathAndFormat.formatIndianRupees(oldSummary.totalRakam)} → ${MathAndFormat.formatIndianRupees(newSummary.totalRakam)}",
                        fontWeight = FontWeight.Bold,
                    )
                    Text("${stringResource(R.string.detail_received)}: ${MathAndFormat.formatIndianRupees(oldSummary.parapat)} → ${MathAndFormat.formatIndianRupees(newSummary.parapat)}")
                }
            },
            confirmButton = {
                Button(onClick = {
                    val toSave = pendingSaveBilti!!
                    showEditConfirm = false
                    pendingSaveBilti = null
                    dispatchSave(toSave)
                }) { Text(stringResource(R.string.form_edit_confirm_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showEditConfirm = false; pendingSaveBilti = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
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
                        Text(stringResource(if (isEdit) R.string.form_title_edit else R.string.form_title_new))
                        if (isDemoMode) DemoBadge() else SheetBadge()
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("form_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${MathAndFormat.formatIndianNumber(previewSummary.totalPeti)} peti · ${MathAndFormat.formatIndianNumber(previewSummary.totalWajan)} kg",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${stringResource(R.string.detail_total_amount)}: ${MathAndFormat.formatIndianRupees(previewSummary.totalRakam)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (previewSummary.isAdvance) {
                                "${stringResource(R.string.detail_balance_advance)}: ${MathAndFormat.formatIndianRupees(previewSummary.baaki.abs())}"
                            } else {
                                "${stringResource(R.string.detail_balance_due)}: ${MathAndFormat.formatIndianRupees(previewSummary.baaki)}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (previewSummary.isAdvance) statusColors.warning
                            else if (previewSummary.baaki > BigDecimal.ZERO) statusColors.due
                            else statusColors.ok,
                        )
                        Button(
                            onClick = {
                                if (party.isBlank() || farm.isBlank() || maalCards.none { it.maal.isNotBlank() }) {
                                    validationErrorRes = R.string.form_error_required
                                    return@Button
                                }
                                validationErrorRes = null
                                val built = buildBiltiFromDraft(
                                    biltiId = stableBiltiId,
                                    dinak = dinak,
                                    party = party,
                                    farm = farm,
                                    grahak = grahak,
                                    biltiNo = biltiNo,
                                    note = note,
                                    parapatText = parapatText,
                                    cards = maalCards.toList(),
                                    baseRev = existingBilti?.rev ?: 1,
                                    photoLink = existingBilti?.photoLink.orEmpty(),
                                    haalat = existingBilti?.haalat ?: RecordStatus.CHALU,
                                )
                                val warnings = BiltiCalculator.checkPreSaveWarnings(built, allBiltis, today)
                                if (warnings.isNotEmpty()) {
                                    pendingSaveBilti = built
                                    activeWarnings = warnings
                                } else if (isEdit) {
                                    pendingSaveBilti = built
                                    showEditConfirm = true
                                } else {
                                    dispatchSave(built)
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("form_save_btn"),
                        ) {
                            Text(stringResource(R.string.action_save), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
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
                if (draftRestoredNotice) {
                    Surface(
                        color = statusColors.warningContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.form_draft_restored),
                                style = MaterialTheme.typography.bodyMedium,
                                color = statusColors.warning,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                draftRestoredNotice = false
                                party = ""
                                farm = ""
                                grahak = ""
                                biltiNo = ""
                                note = ""
                                parapatText = ""
                                maalCards.clear()
                                maalCards.add(MaalCardDraft())
                                onSaveDraft(null)
                            }) { Text(stringResource(R.string.form_draft_discard)) }
                        }
                    }
                }

                if (validationErrorRes != null) {
                    Surface(
                        color = statusColors.dueContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(validationErrorRes!!),
                            color = statusColors.due,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                // Header section: simple fields visible by default
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PickerField(
                            label = stringResource(R.string.form_date),
                            value = dinak.format(IndianDateFormatter),
                            trailingIcon = { Icon(Icons.Filled.DateRange, contentDescription = stringResource(R.string.cd_pick_date)) },
                            onClick = { showDatePicker = true },
                            testTag = "form_date_field",
                        )
                        PickerField(
                            label = stringResource(R.string.form_party),
                            value = party,
                            onClick = { pickerTarget = PickerTarget.Party },
                            testTag = "form_party_field",
                        )
                        PickerField(
                            label = stringResource(R.string.form_farm),
                            value = farm,
                            onClick = { pickerTarget = PickerTarget.Farm },
                            testTag = "form_farm_field",
                        )

                        // Optional header fields collapsed by default
                        TextButton(
                            onClick = { showMoreHeaderFields = !showMoreHeaderFields },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("form_more_header_toggle"),
                        ) {
                            Icon(
                                if (showMoreHeaderFields) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                stringResource(
                                    if (showMoreHeaderFields) R.string.form_hide_more_details
                                    else R.string.form_more_details
                                )
                            )
                        }

                        AnimatedVisibility(visible = showMoreHeaderFields) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = grahak,
                                    onValueChange = { grahak = it },
                                    label = { Text(stringResource(R.string.form_grahak)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = biltiNo,
                                    onValueChange = { biltiNo = it },
                                    label = { Text(stringResource(R.string.form_bilti_no)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    modifier = Modifier.fillMaxWidth().testTag("form_bilti_no_input"),
                                )
                                OutlinedTextField(
                                    value = note,
                                    onValueChange = { note = it },
                                    label = { Text(stringResource(R.string.form_note)) },
                                    maxLines = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                // Maal Cards (Simple First: ONLY Maal, Peti, Wajan, Rate, Rakam visible initially)
                maalCards.forEachIndexed { cardIdx, card ->
                    val cardSubSummary = remember(card) {
                        val temp = buildBiltiFromDraft("tmp", dinak, party, farm, "", "", "", "", listOf(card))
                        BiltiCalculator.summarizeBilti(temp)
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("maal_card_$cardIdx"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PickerField(
                                    label = stringResource(R.string.form_maal),
                                    value = card.maal,
                                    onClick = { pickerTarget = PickerTarget.Maal(cardIdx) },
                                    modifier = Modifier.weight(1f),
                                    testTag = "form_maal_field_$cardIdx",
                                )
                                if (maalCards.size > 1) {
                                    IconButton(onClick = { maalCards.removeAt(cardIdx) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.cd_remove_maal))
                                    }
                                }
                            }

                            card.varietyLines.forEachIndexed { lineIdx, line ->
                                LineEntryEditor(
                                    line = line,
                                    showVarietyField = card.showVarietyFields,
                                    showRemoveLine = card.varietyLines.size > 1,
                                    onPickVariety = { pickerTarget = PickerTarget.Variety(cardIdx, lineIdx) },
                                    onRemoveLine = {
                                        val next = card.varietyLines.toMutableList().also { it.removeAt(lineIdx) }
                                        maalCards[cardIdx] = card.copy(varietyLines = next)
                                    },
                                    onChange = { updated ->
                                        val next = card.varietyLines.toMutableList()
                                        next[lineIdx] = updated
                                        maalCards[cardIdx] = card.copy(varietyLines = next)
                                    },
                                )
                                if (lineIdx < card.varietyLines.lastIndex) {
                                    HorizontalDivider(color = statusColors.cardBorder)
                                }
                            }

                            // Progressive disclosure row: "+ Variety jodo" and "Chhat hai" switch
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        val current = maalCards[cardIdx]
                                        val nextLines = if (!current.showVarietyFields) {
                                            current.varietyLines
                                        } else {
                                            current.varietyLines + LineDraft(prakar = LineType.VARIETY, rateUnit = RateUnit.KG)
                                        }
                                        maalCards[cardIdx] = current.copy(showVarietyFields = true, varietyLines = nextLines)
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("form_add_variety_btn_$cardIdx"),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.form_add_variety))
                                }

                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.form_chhat_switch), style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = card.chhatEnabled,
                                        onCheckedChange = { checked ->
                                            if (checked) {
                                                maalCards[cardIdx] = card.copy(chhatEnabled = true)
                                            } else {
                                                val c = card.chhatLine
                                                val hasData = c.petiText.isNotBlank() || c.wajanText.isNotBlank() || c.rateText.isNotBlank() || c.rakamText.isNotBlank()
                                                if (hasData) chhatOffConfirmCardIdx = cardIdx
                                                else maalCards[cardIdx] = card.copy(chhatEnabled = false)
                                            }
                                        },
                                        modifier = Modifier.testTag("form_chhat_switch_$cardIdx"),
                                    )
                                }
                            }

                            AnimatedVisibility(visible = card.chhatEnabled) {
                                Surface(
                                    color = statusColors.warningContainer.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.form_chhat_label),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = statusColors.warning,
                                        )
                                        LineEntryEditor(
                                            line = card.chhatLine,
                                            showVarietyField = false,
                                            showRemoveLine = false,
                                            onPickVariety = {},
                                            onRemoveLine = {},
                                            onChange = { updated -> maalCards[cardIdx] = card.copy(chhatLine = updated) },
                                        )
                                    }
                                }
                            }

                            if (card.maal.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.form_maal_subtotal,
                                            card.maal,
                                            MathAndFormat.formatIndianNumber(cardSubSummary.totalPeti),
                                            MathAndFormat.formatIndianNumber(cardSubSummary.totalWajan),
                                            MathAndFormat.formatIndianRupees(cardSubSummary.totalRakam),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Add another Maal button
                OutlinedButton(
                    onClick = { maalCards.add(MaalCardDraft()) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("form_add_maal_btn"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.form_add_other_maal))
                }

                // Parapat (single field for whole bilti)
                OutlinedTextField(
                    value = parapatText,
                    onValueChange = { parapatText = it },
                    label = { Text(stringResource(R.string.form_parapat)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    singleLine = true,
                    supportingText = if (parapatText.contains("+")) {
                        val p = MathAndFormat.parseExpression(parapatText)
                        if (p != null) { { Text(stringResource(R.string.form_parsed_hint, MathAndFormat.formatIndianNumber(p))) } } else null
                    } else null,
                    modifier = Modifier.fillMaxWidth().testTag("form_parapat_input"),
                )

                // Optional photo attachment (Real Sheet mode only — zero broad storage permissions)
                if (!isDemoMode) {
                    val existingLocalFile = remember(existingLocalPhotoPath) {
                        existingLocalPhotoPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
                    }
                    val previewModel: Any? = when {
                        selectedPhotoUri != null -> selectedPhotoUri
                        !photoCleared && existingLocalFile != null -> existingLocalFile
                        else -> null
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("form_photo_card"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.photo_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            if (previewModel != null) {
                                AsyncImage(
                                    model = previewModel,
                                    contentDescription = stringResource(R.string.photo_preview_cd),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                )
                                TextButton(
                                    onClick = {
                                        selectedPhotoUri = null
                                        photoCleared = true
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("form_photo_remove_btn"),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.photo_remove))
                                }
                            } else if (!existingBilti?.photoLink.isNullOrBlank()) {
                                Text(
                                    text = stringResource(R.string.photo_status_uploaded),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = statusColors.ok,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("form_photo_gallery_btn"),
                                ) {
                                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.photo_pick_gallery), maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val (_, uri) = PhotoProcessor.createCameraCaptureUri(context, stableBiltiId)
                                        pendingCameraUri = uri
                                        cameraLauncher.launch(uri)
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("form_photo_camera_btn"),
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
        }
    }
}

@Composable
private fun LineEntryEditor(
    line: LineDraft,
    showVarietyField: Boolean,
    showRemoveLine: Boolean,
    onPickVariety: () -> Unit,
    onRemoveLine: () -> Unit,
    onChange: (LineDraft) -> Unit,
) {
    val statusColors = FarmerBookThemeTokens.status

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showVarietyField || showRemoveLine) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showVarietyField) {
                    PickerField(
                        label = stringResource(R.string.form_variety),
                        value = line.variety,
                        onClick = onPickVariety,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                if (showRemoveLine) {
                    IconButton(onClick = onRemoveLine) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.cd_remove_line))
                    }
                }
            }
        }

        // Peti & Wajan (support 50+90)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = line.petiText,
                onValueChange = { txt ->
                    val next = line.copy(petiText = txt)
                    onChange(recalcFromRate(next))
                },
                label = { Text(stringResource(R.string.form_peti)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                singleLine = true,
                supportingText = if (line.petiText.contains("+")) {
                    val p = MathAndFormat.parseExpression(line.petiText)
                    if (p != null) { { Text(stringResource(R.string.form_parsed_hint, MathAndFormat.formatIndianNumber(p))) } } else null
                } else null,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = line.wajanText,
                onValueChange = { txt ->
                    val next = line.copy(wajanText = txt)
                    onChange(recalcFromRate(next))
                },
                label = { Text(stringResource(R.string.form_wajan)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                singleLine = true,
                supportingText = if (line.wajanText.contains("+")) {
                    val p = MathAndFormat.parseExpression(line.wajanText)
                    if (p != null) { { Text(stringResource(R.string.form_parsed_hint, MathAndFormat.formatIndianNumber(p))) } } else null
                } else null,
                modifier = Modifier.weight(1f),
            )
        }

        // Rate Unit Toggle (per kg / per peti)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = line.rateUnit == RateUnit.KG,
                onClick = { onChange(recalcFromRate(line.copy(rateUnit = RateUnit.KG))) },
                label = { Text(stringResource(R.string.form_rate_per_kg)) },
            )
            FilterChip(
                selected = line.rateUnit == RateUnit.PETI,
                onClick = { onChange(recalcFromRate(line.copy(rateUnit = RateUnit.PETI))) },
                label = { Text(stringResource(R.string.form_rate_per_peti)) },
            )
        }

        // Rate & Rakam
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = line.rateText,
                onValueChange = { txt ->
                    onChange(recalcFromRate(line.copy(rateText = txt)))
                },
                label = { Text(stringResource(R.string.form_rate)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = line.rakamText,
                onValueChange = { txt ->
                    val amt = MathAndFormat.parseExpression(txt)
                    val derivedRate = BiltiCalculator.calculateRateFromRakam(
                        peti = MathAndFormat.parseExpression(line.petiText),
                        wajan = MathAndFormat.parseExpression(line.wajanText),
                        rakam = amt,
                        rateUnit = line.rateUnit,
                    )
                    onChange(
                        line.copy(
                            rakamText = txt,
                            rateText = derivedRate?.stripTrailingZeros()?.toPlainString() ?: line.rateText,
                            rakamManuallyEdited = txt.isNotBlank(),
                            pendingSuggestedRakam = null,
                        )
                    )
                },
                label = { Text(stringResource(R.string.form_rakam)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }

        // Ask before overwriting manually entered Rakam
        if (line.pendingSuggestedRakam != null) {
            Surface(
                color = statusColors.warningContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.form_update_rakam_prompt, MathAndFormat.formatIndianRupees(line.pendingSuggestedRakam)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = statusColors.warning,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        onChange(
                            line.copy(
                                rakamText = line.pendingSuggestedRakam.stripTrailingZeros().toPlainString(),
                                rakamManuallyEdited = false,
                                pendingSuggestedRakam = null,
                            )
                        )
                    }) { Text(stringResource(R.string.form_update_rakam_yes)) }
                    TextButton(onClick = {
                        onChange(line.copy(pendingSuggestedRakam = null))
                    }) { Text(stringResource(R.string.form_update_rakam_no)) }
                }
            }
        }
    }
}

@Composable
private fun PickerField(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: @Composable (() -> Unit)? = null,
    testTag: String = "",
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = trailingIcon ?: { Icon(Icons.Filled.ExpandMore, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(onClick = onClick),
        )
    }
}

private fun recalcFromRate(line: LineDraft): LineDraft {
    val result = BiltiCalculator.calculateLineFromRate(
        peti = MathAndFormat.parseExpression(line.petiText),
        wajan = MathAndFormat.parseExpression(line.wajanText),
        rate = MathAndFormat.parseExpression(line.rateText),
        rateUnit = line.rateUnit,
        existingRakam = MathAndFormat.parseExpression(line.rakamText),
        rakamManuallyEdited = line.rakamManuallyEdited,
    )
    return if (result.askUpdateRakamTo != null) {
        line.copy(pendingSuggestedRakam = result.askUpdateRakamTo)
    } else {
        line.copy(
            rakamText = result.rakam?.stripTrailingZeros()?.toPlainString() ?: line.rakamText,
            pendingSuggestedRakam = null,
        )
    }
}

private fun BiltiLine.toDraft() = LineDraft(
    lineId = lineId,
    prakar = prakar,
    variety = variety,
    petiText = peti?.stripTrailingZeros()?.toPlainString() ?: "",
    wajanText = wajan?.stripTrailingZeros()?.toPlainString() ?: "",
    rateText = rate?.stripTrailingZeros()?.toPlainString() ?: "",
    rateUnit = rateUnit,
    rakamText = rakam?.stripTrailingZeros()?.toPlainString() ?: "",
    rakamManuallyEdited = rakamManuallyEdited,
)

private fun buildBiltiFromDraft(
    biltiId: String,
    dinak: LocalDate,
    party: String,
    farm: String,
    grahak: String,
    biltiNo: String,
    note: String,
    parapatText: String,
    cards: List<MaalCardDraft>,
    baseRev: Int = 1,
    photoLink: String = "",
    haalat: RecordStatus = RecordStatus.CHALU,
): Bilti {
    val lines = mutableListOf<BiltiLine>()
    var order = 1
    for (card in cards) {
        if (card.maal.isBlank()) continue
        for (l in card.varietyLines) {
            lines += BiltiLine(
                lineId = l.lineId,
                biltiId = biltiId,
                order = order++,
                maal = NameNormalizer.cleanDisplay(card.maal),
                prakar = LineType.VARIETY,
                variety = NameNormalizer.cleanDisplay(l.variety),
                peti = MathAndFormat.parseExpression(l.petiText),
                wajan = MathAndFormat.parseExpression(l.wajanText),
                rate = MathAndFormat.parseExpression(l.rateText),
                rateUnit = l.rateUnit,
                rakam = MathAndFormat.parseExpression(l.rakamText),
                rakamManuallyEdited = l.rakamManuallyEdited,
                haalat = haalat,
                rev = baseRev,
            )
        }
        if (card.chhatEnabled) {
            val c = card.chhatLine
            lines += BiltiLine(
                lineId = c.lineId,
                biltiId = biltiId,
                order = order++,
                maal = NameNormalizer.cleanDisplay(card.maal),
                prakar = LineType.CHHAT,
                variety = "",
                peti = MathAndFormat.parseExpression(c.petiText),
                wajan = MathAndFormat.parseExpression(c.wajanText),
                rate = MathAndFormat.parseExpression(c.rateText),
                rateUnit = c.rateUnit,
                rakam = MathAndFormat.parseExpression(c.rakamText),
                rakamManuallyEdited = c.rakamManuallyEdited,
                haalat = haalat,
                rev = baseRev,
            )
        }
    }
    return Bilti(
        biltiId = biltiId,
        dinak = dinak,
        party = NameNormalizer.cleanDisplay(party),
        farm = NameNormalizer.cleanDisplay(farm),
        grahak = NameNormalizer.cleanDisplay(grahak),
        biltiNo = NameNormalizer.cleanDisplay(biltiNo),
        photoLink = photoLink,
        note = NameNormalizer.cleanDisplay(note),
        parapat = MathAndFormat.parseExpression(parapatText),
        haalat = haalat,
        rev = baseRev,
        lines = lines,
    )
}

private data class DecodedDraft(
    val dinak: LocalDate,
    val party: String,
    val farm: String,
    val grahak: String,
    val biltiNo: String,
    val note: String,
    val parapatText: String,
    val cards: List<MaalCardDraft>,
)

private fun encodeDraft(
    dinak: LocalDate,
    party: String,
    farm: String,
    grahak: String,
    biltiNo: String,
    note: String,
    parapatText: String,
    cards: List<MaalCardDraft>,
): String = JSONObject().apply {
    put("dinak", dinak.toString())
    put("party", party)
    put("farm", farm)
    put("grahak", grahak)
    put("biltiNo", biltiNo)
    put("note", note)
    put("parapatText", parapatText)
    put("cards", JSONArray().apply {
        cards.forEach { card ->
            put(JSONObject().apply {
                put("maal", card.maal)
                put("showVarietyFields", card.showVarietyFields)
                put("chhatEnabled", card.chhatEnabled)
                put("varietyLines", JSONArray().apply { card.varietyLines.forEach { put(encodeLine(it)) } })
                put("chhatLine", encodeLine(card.chhatLine))
            })
        }
    })
}.toString()

private fun encodeLine(l: LineDraft) = JSONObject().apply {
    put("variety", l.variety)
    put("peti", l.petiText)
    put("wajan", l.wajanText)
    put("rate", l.rateText)
    put("rateUnit", l.rateUnit.name)
    put("rakam", l.rakamText)
    put("manual", l.rakamManuallyEdited)
}

private fun decodeDraft(raw: String): DecodedDraft? = runCatching {
    val obj = JSONObject(raw)
    val cardsArr = obj.optJSONArray("cards") ?: JSONArray()
    val cards = mutableListOf<MaalCardDraft>()
    for (i in 0 until cardsArr.length()) {
        val c = cardsArr.getJSONObject(i)
        val vArr = c.optJSONArray("varietyLines") ?: JSONArray()
        val vLines = mutableListOf<LineDraft>()
        for (j in 0 until vArr.length()) vLines.add(decodeLine(vArr.getJSONObject(j), LineType.VARIETY))
        cards.add(
            MaalCardDraft(
                maal = c.optString("maal"),
                showVarietyFields = c.optBoolean("showVarietyFields"),
                chhatEnabled = c.optBoolean("chhatEnabled"),
                varietyLines = vLines.ifEmpty { listOf(LineDraft(prakar = LineType.VARIETY, rateUnit = RateUnit.KG)) },
                chhatLine = c.optJSONObject("chhatLine")?.let { decodeLine(it, LineType.CHHAT) }
                    ?: LineDraft(prakar = LineType.CHHAT, rateUnit = RateUnit.PETI),
            )
        )
    }
    DecodedDraft(
        dinak = runCatching { LocalDate.parse(obj.optString("dinak")) }.getOrDefault(LocalDate.now()),
        party = obj.optString("party"),
        farm = obj.optString("farm"),
        grahak = obj.optString("grahak"),
        biltiNo = obj.optString("biltiNo"),
        note = obj.optString("note"),
        parapatText = obj.optString("parapatText"),
        cards = cards,
    )
}.getOrNull()

private fun decodeLine(o: JSONObject, type: LineType) = LineDraft(
    prakar = type,
    variety = o.optString("variety"),
    petiText = o.optString("peti"),
    wajanText = o.optString("wajan"),
    rateText = o.optString("rate"),
    rateUnit = runCatching { RateUnit.valueOf(o.optString("rateUnit")) }
        .getOrDefault(if (type == LineType.CHHAT) RateUnit.PETI else RateUnit.KG),
    rakamText = o.optString("rakam"),
    rakamManuallyEdited = o.optBoolean("manual"),
)
