package `in`.farmerbook.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import `in`.farmerbook.app.R
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiSummary
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import `in`.farmerbook.app.ui.viewmodel.DateFilterMode
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

val IndianDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
fun DemoBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.testTag("demo_badge"),
        color = MaterialTheme.colorScheme.secondary,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = stringResource(R.string.demo_badge),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondary,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun StatusTag(
    text: String,
    fg: Color,
    bg: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun DateFilterChipRow(
    selectedMode: DateFilterMode,
    includeAll: Boolean = false,
    onSelect: (DateFilterMode) -> Unit,
    onPickCustom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val modes = buildList {
            if (includeAll) add(DateFilterMode.ALL to R.string.filter_all_time)
            add(DateFilterMode.TODAY to R.string.filter_today)
            add(DateFilterMode.THIS_MONTH to R.string.filter_this_month)
            add(DateFilterMode.THIS_FY to R.string.filter_this_fy)
        }
        modes.forEach { (mode, labelRes) ->
            FilterChip(
                selected = selectedMode == mode,
                onClick = { onSelect(mode) },
                label = { Text(stringResource(labelRes)) },
                leadingIcon = if (selectedMode == mode) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.testTag("date_chip_${mode.name.lowercase()}"),
            )
        }
        FilterChip(
            selected = selectedMode == DateFilterMode.CUSTOM,
            onClick = onPickCustom,
            label = { Text(stringResource(R.string.filter_custom_date)) },
            leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.size(16.dp)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            modifier = Modifier.testTag("date_chip_custom"),
        )
    }
}

@Composable
fun BiltiListCard(
    bilti: Bilti,
    summary: BiltiSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = FarmerBookThemeTokens.status
    val maalNames = summary.maalSummaries.joinToString(", ") { it.maalDisplay }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("bilti_card_${bilti.biltiId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColors.cardBorder),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bilti.party,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${bilti.dinak.format(IndianDateFormatter)} · ${
                            if (bilti.biltiNo.isNotBlank()) stringResource(R.string.bikri_bilti_no_label, bilti.biltiNo)
                            else stringResource(R.string.bikri_no_bilti_no)
                        } · ${bilti.farm}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = MathAndFormat.formatIndianRupees(summary.totalRakam),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    when {
                        summary.isAdvance -> StatusTag(
                            text = "${stringResource(R.string.status_advance)} ${MathAndFormat.formatIndianRupees(summary.baaki.abs())}",
                            fg = statusColors.warning,
                            bg = statusColors.warningContainer,
                        )
                        summary.baaki.compareTo(BigDecimal.ZERO) > 0 -> StatusTag(
                            text = "${stringResource(R.string.status_due)} ${MathAndFormat.formatIndianRupees(summary.baaki)}",
                            fg = statusColors.due,
                            bg = statusColors.dueContainer,
                        )
                        summary.pendingAmountLineCount == 0 -> StatusTag(
                            text = stringResource(R.string.status_paid),
                            fg = statusColors.ok,
                            bg = statusColors.okContainer,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = maalNames.ifBlank { "-" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.bilti_meta_peti_kg,
                        MathAndFormat.formatIndianNumber(summary.totalPeti),
                        MathAndFormat.formatIndianNumber(summary.totalWajan),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Clear word-based badges (never color-only)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (summary.pendingAmountLineCount > 0) {
                    StatusTag(
                        text = stringResource(R.string.status_amount_pending),
                        fg = statusColors.due,
                        bg = statusColors.dueContainer,
                    )
                }
                if (bilti.photoLink.isBlank()) {
                    StatusTag(
                        text = stringResource(R.string.status_no_photo),
                        fg = MaterialTheme.colorScheme.onSurfaceVariant,
                        bg = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    body: String,
    ctaText: String? = null,
    onCtaClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val statusColors = FarmerBookThemeTokens.status
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColors.cardBorder),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(text = body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ctaText != null && onCtaClick != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = onCtaClick, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(ctaText)
                }
            }
        }
    }
}

/**
 * Searchable picker with "+ Naya jodo" and mandatory fuzzy-match prompt ("Kya ye wahi hai?").
 * Never auto-merges similar names.
 */
@Composable
fun SearchableNamePickerDialog(
    title: String,
    existingItems: List<String>,
    allowBlank: Boolean = false,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var similarPromptName by remember { mutableStateOf<String?>(null) }
    val statusColors = FarmerBookThemeTokens.status

    val filtered = remember(query, existingItems) {
        val q = NameNormalizer.normalizeKey(query)
        if (q.isEmpty()) existingItems
        else existingItems.filter { NameNormalizer.normalizeKey(it).contains(q) }
    }
    val exactMatchExists = remember(query, existingItems) {
        val clean = NameNormalizer.cleanDisplay(query)
        clean.isEmpty() || existingItems.any { NameNormalizer.isSameName(it, clean) }
    }

    if (similarPromptName != null) {
        val suggested = similarPromptName!!
        AlertDialog(
            onDismissRequest = { similarPromptName = null },
            icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = statusColors.warning) },
            title = { Text(stringResource(R.string.warning_similar_name, suggested)) },
            confirmButton = {
                Button(onClick = {
                    similarPromptName = null
                    onSelect(suggested)
                }) { Text(stringResource(R.string.warning_use_existing)) }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    val clean = NameNormalizer.cleanDisplay(query)
                    similarPromptName = null
                    onSelect(clean)
                }) { Text(stringResource(R.string.warning_keep_new)) }
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.cd_search)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("picker_search_input"),
                )
                if (!exactMatchExists) {
                    val clean = NameNormalizer.cleanDisplay(query)
                    OutlinedButton(
                        onClick = {
                            val similar = NameNormalizer.findSimilarNames(clean, existingItems)
                            if (similar.isNotEmpty()) {
                                similarPromptName = similar.first()
                            } else {
                                onSelect(clean)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("picker_add_new_btn"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.form_add_new_option, clean))
                    }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                ) {
                    if (allowBlank) {
                        item {
                            TextButton(
                                onClick = { onSelect("") },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("—", modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    items(filtered, key = { it }) { item ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelect(item) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(text = item, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FarmerBookDatePickerDialog(
    initialDate: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialMillis = remember(initialDate) {
        initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val millis = state.selectedDateMillis
                val picked = if (millis != null) {
                    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                } else initialDate
                onDateSelected(picked)
            }) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    ) {
        DatePicker(state = state)
    }
}
