package `in`.farmerbook.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.farmerbook.app.R
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.ui.components.BiltiListCard
import `in`.farmerbook.app.ui.components.DateFilterChipRow
import `in`.farmerbook.app.ui.components.EmptyStateCard
import `in`.farmerbook.app.ui.components.FarmerBookDatePickerDialog
import `in`.farmerbook.app.ui.components.SearchableNamePickerDialog
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import `in`.farmerbook.app.ui.viewmodel.BikriFilterState
import `in`.farmerbook.app.ui.viewmodel.DateFilterMode
import `in`.farmerbook.app.ui.viewmodel.FarmerBookUiState
import java.math.BigDecimal

@Composable
fun BikriListScreen(
    state: FarmerBookUiState,
    onUpdateFilter: ((BikriFilterState) -> BikriFilterState) -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenNewBilti: () -> Unit,
) {
    val filter = state.bikriFilter
    val filtered = state.bikriFilteredBiltis
    val statusColors = FarmerBookThemeTokens.status

    var pickingParty by remember { mutableStateOf(false) }
    var pickingFarm by remember { mutableStateOf(false) }
    var pickingMaal by remember { mutableStateOf(false) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }
    var tempStart by remember { mutableStateOf(filter.customStart ?: state.today.minusDays(30)) }

    if (pickingParty) {
        SearchableNamePickerDialog(
            title = stringResource(R.string.bikri_filter_party),
            existingItems = state.parties,
            allowBlank = true,
            onSelect = { name ->
                pickingParty = false
                onUpdateFilter { it.copy(selectedParty = name.ifBlank { null }) }
            },
            onDismiss = { pickingParty = false },
        )
    }
    if (pickingFarm) {
        SearchableNamePickerDialog(
            title = stringResource(R.string.bikri_filter_farm),
            existingItems = state.farms,
            allowBlank = true,
            onSelect = { name ->
                pickingFarm = false
                onUpdateFilter { it.copy(selectedFarm = name.ifBlank { null }) }
            },
            onDismiss = { pickingFarm = false },
        )
    }
    if (pickingMaal) {
        SearchableNamePickerDialog(
            title = stringResource(R.string.bikri_filter_maal),
            existingItems = state.maals,
            allowBlank = true,
            onSelect = { name ->
                pickingMaal = false
                onUpdateFilter { it.copy(selectedMaal = name.ifBlank { null }) }
            },
            onDismiss = { pickingMaal = false },
        )
    }
    if (pickingStart) {
        FarmerBookDatePickerDialog(
            initialDate = tempStart,
            onDateSelected = {
                tempStart = it
                pickingStart = false
                pickingEnd = true
            },
            onDismiss = { pickingStart = false },
        )
    }
    if (pickingEnd) {
        FarmerBookDatePickerDialog(
            initialDate = filter.customEnd ?: state.today,
            onDateSelected = { end ->
                pickingEnd = false
                val start = if (tempStart.isAfter(end)) end else tempStart
                onUpdateFilter { it.copy(dateFilterMode = DateFilterMode.CUSTOM, customStart = start, customEnd = end) }
            },
            onDismiss = { pickingEnd = false },
        )
    }

    val totals = remember(filtered, state.summariesById) {
        var kg = BigDecimal.ZERO
        var rakam = BigDecimal.ZERO
        var due = BigDecimal.ZERO
        for (b in filtered) {
            val s = state.summariesById[b.biltiId] ?: continue
            kg = kg.add(s.totalWajan)
            rakam = rakam.add(s.totalRakam)
            if (s.baaki > BigDecimal.ZERO) due = due.add(s.baaki)
        }
        Triple(kg, rakam, due)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = filter.query,
                    onValueChange = { q -> onUpdateFilter { it.copy(query = q) } },
                    placeholder = { Text(stringResource(R.string.bikri_search_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (filter.query.isNotEmpty()) {
                            IconButton(onClick = { onUpdateFilter { it.copy(query = "") } }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("bikri_search_input"),
                )

                DateFilterChipRow(
                    selectedMode = filter.dateFilterMode,
                    includeAll = true,
                    onSelect = { mode -> onUpdateFilter { it.copy(dateFilterMode = mode) } },
                    onPickCustom = { pickingStart = true },
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = filter.pendingAmountOnly,
                        onClick = { onUpdateFilter { it.copy(pendingAmountOnly = !it.pendingAmountOnly) } },
                        label = { Text(stringResource(R.string.bikri_filter_pending_amount)) },
                        leadingIcon = if (filter.pendingAmountOnly) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        modifier = Modifier.testTag("filter_pending_amount"),
                    )
                    FilterChip(
                        selected = filter.hasDueOnly,
                        onClick = { onUpdateFilter { it.copy(hasDueOnly = !it.hasDueOnly) } },
                        label = { Text(stringResource(R.string.bikri_filter_has_due)) },
                        leadingIcon = if (filter.hasDueOnly) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        modifier = Modifier.testTag("filter_has_due"),
                    )
                    FilterChip(
                        selected = filter.selectedParty != null,
                        onClick = { pickingParty = true },
                        label = { Text(filter.selectedParty ?: stringResource(R.string.bikri_filter_party)) },
                    )
                    FilterChip(
                        selected = filter.selectedFarm != null,
                        onClick = { pickingFarm = true },
                        label = { Text(filter.selectedFarm ?: stringResource(R.string.bikri_filter_farm)) },
                    )
                    FilterChip(
                        selected = filter.selectedMaal != null,
                        onClick = { pickingMaal = true },
                        label = { Text(filter.selectedMaal ?: stringResource(R.string.bikri_filter_maal)) },
                    )
                    if (state.trashBiltis.isNotEmpty()) {
                        FilterChip(
                            selected = false,
                            onClick = onOpenTrash,
                            label = { Text(stringResource(R.string.bikri_trash_chip, state.trashBiltis.size)) },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("bikri_trash_chip"),
                        )
                    }
                }

                // Filtered totals summary bar
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    R.string.bikri_summary_bar,
                                    filtered.size,
                                    MathAndFormat.formatIndianNumber(totals.first),
                                    MathAndFormat.formatIndianRupees(totals.second),
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.bikri_summary_due, MathAndFormat.formatIndianRupees(totals.third)),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (totals.third > BigDecimal.ZERO) statusColors.due else MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        if (filter.hasActiveFilter) {
                            TextButton(onClick = { onUpdateFilter { BikriFilterState() } }) {
                                Text(stringResource(R.string.action_reset_filters))
                            }
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("bikri_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (filtered.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = if (filter.hasActiveFilter) stringResource(R.string.bikri_empty_filtered)
                            else stringResource(R.string.home_empty_title),
                            body = stringResource(R.string.home_empty_body),
                            ctaText = if (filter.hasActiveFilter) stringResource(R.string.action_reset_filters)
                            else stringResource(R.string.empty_bikri_cta),
                            onCtaClick = if (filter.hasActiveFilter) {
                                { onUpdateFilter { BikriFilterState() } }
                            } else onOpenNewBilti,
                        )
                    }
                } else {
                    items(filtered, key = { it.biltiId }) { bilti ->
                        val summary = state.summariesById[bilti.biltiId] ?: return@items
                        BiltiListCard(
                            bilti = bilti,
                            summary = summary,
                            onClick = { onOpenDetail(bilti.biltiId) },
                        )
                    }
                }
            }
        }
    }
}
