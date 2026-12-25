package `in`.farmerbook.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import `in`.farmerbook.app.ui.components.StatusTag
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import `in`.farmerbook.app.ui.viewmodel.DateFilterMode
import `in`.farmerbook.app.ui.viewmodel.FarmerBookUiState
import `in`.farmerbook.app.ui.viewmodel.HisabTab
import java.math.BigDecimal
import java.time.LocalDate

@Composable
fun HisabScreen(
    state: FarmerBookUiState,
    onSelectDateMode: (DateFilterMode, LocalDate?, LocalDate?) -> Unit,
    onSelectTab: (HisabTab) -> Unit,
    onOpenDetail: (HisabTab, String, String) -> Unit,
    onSharePdf: (HisabTab) -> Unit = {},
) {
    val statusColors = FarmerBookThemeTokens.status
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }
    var tempStart by remember { mutableStateOf(state.homeCustomStart ?: state.today.minusDays(30)) }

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
            initialDate = state.homeCustomEnd ?: state.today,
            onDateSelected = { end ->
                pickingEnd = false
                val start = if (tempStart.isAfter(end)) end else tempStart
                onSelectDateMode(DateFilterMode.CUSTOM, start, end)
            },
            onDismiss = { pickingEnd = false },
        )
    }

    val groupRows = remember(state.homeFilteredBiltis, state.hisabTab) {
        state.groupRows(state.hisabTab)
    }
    val maalRows = remember(state.homeFilteredBiltis, state.hisabTab) {
        if (state.hisabTab == HisabTab.MAAL) state.maalRows() else emptyList()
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
                DateFilterChipRow(
                    selectedMode = state.homeDateMode,
                    onSelect = { onSelectDateMode(it, null, null) },
                    onPickCustom = { pickingStart = true },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val tabs = listOf(
                        HisabTab.PARTY to R.string.hisab_tab_party,
                        HisabTab.FARM to R.string.hisab_tab_farm,
                        HisabTab.MAAL to R.string.hisab_tab_maal,
                        HisabTab.DAY to R.string.hisab_tab_day,
                        HisabTab.MONTH to R.string.hisab_tab_month,
                    )
                    tabs.forEach { (tab, labelRes) ->
                        FilterChip(
                            selected = state.hisabTab == tab,
                            onClick = { onSelectTab(tab) },
                            label = { Text(stringResource(labelRes)) },
                            modifier = Modifier.testTag("hisab_tab_${tab.name.lowercase()}"),
                        )
                    }
                }
                if (state.hisabTab == HisabTab.MAAL) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.hisab_maal_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onSharePdf(state.hisabTab) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("hisab_pdf_share_btn"),
                ) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_pdf_share))
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("hisab_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.hisabTab == HisabTab.MAAL) {
                    if (maalRows.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = stringResource(R.string.hisab_empty),
                                body = stringResource(R.string.home_empty_body),
                            )
                        }
                    } else {
                        items(maalRows, key = { it.maalKey }) { row ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenDetail(HisabTab.MAAL, row.maalKey, row.maalDisplay) }
                                    .testTag("hisab_maal_row_${row.maalKey}"),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, statusColors.cardBorder),
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = row.maalDisplay,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = MathAndFormat.formatIndianRupees(row.totalRakam),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.bilti_meta_peti_kg,
                                                MathAndFormat.formatIndianNumber(row.totalPeti),
                                                MathAndFormat.formatIndianNumber(row.totalWajan),
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.hisab_maal_rate_label,
                                                MathAndFormat.formatRateOrDash(row.rateExcludingChhat),
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    if (row.pendingAmountLineCount > 0) {
                                        StatusTag(
                                            text = stringResource(R.string.status_amount_pending),
                                            fg = statusColors.due,
                                            bg = statusColors.dueContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (groupRows.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = stringResource(R.string.hisab_empty),
                                body = stringResource(R.string.home_empty_body),
                            )
                        }
                    } else {
                        items(groupRows, key = { it.key }) { row ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenDetail(state.hisabTab, row.key, row.label) }
                                    .testTag("hisab_row_${row.key}"),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, statusColors.cardBorder),
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(row.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "${stringResource(R.string.hisab_entries_count, row.biltiCount)} · ${MathAndFormat.formatIndianNumber(row.totalWajan)} kg",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = MathAndFormat.formatIndianRupees(row.totalRakam),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                            when {
                                                row.isAdvance -> StatusTag(
                                                    text = "${stringResource(R.string.status_advance)} ${MathAndFormat.formatIndianRupees(row.totalBaaki.abs())}",
                                                    fg = statusColors.warning,
                                                    bg = statusColors.warningContainer,
                                                )
                                                row.totalBaaki > BigDecimal.ZERO -> StatusTag(
                                                    text = "${stringResource(R.string.status_due)} ${MathAndFormat.formatIndianRupees(row.totalBaaki)}",
                                                    fg = statusColors.due,
                                                    bg = statusColors.dueContainer,
                                                )
                                                else -> StatusTag(
                                                    text = stringResource(R.string.status_paid),
                                                    fg = statusColors.ok,
                                                    bg = statusColors.okContainer,
                                                )
                                            }
                                        }
                                    }
                                    if (row.pendingAmountLineCount > 0) {
                                        StatusTag(
                                            text = stringResource(R.string.status_amount_pending),
                                            fg = statusColors.due,
                                            bg = statusColors.dueContainer,
                                        )
                                    }
                                }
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
fun HisabDetailScreen(
    state: FarmerBookUiState,
    tab: HisabTab,
    key: String,
    label: String,
    onBack: () -> Unit,
    onSeeEntriesInBikri: () -> Unit,
    onOpenBilti: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val biltis = remember(state.homeFilteredBiltis, tab, key) { state.biltisForHisab(tab, key) }

    val totals = remember(biltis, state.summariesById) {
        var peti = BigDecimal.ZERO
        var wajan = BigDecimal.ZERO
        var rakam = BigDecimal.ZERO
        var parapat = BigDecimal.ZERO
        for (b in biltis) {
            val s = state.summariesById[b.biltiId] ?: continue
            peti = peti.add(s.totalPeti)
            wajan = wajan.add(s.totalWajan)
            rakam = rakam.add(s.totalRakam)
            parapat = parapat.add(s.parapat)
        }
        arrayOf(peti, wajan, rakam, parapat)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hisab_detail_title, label)) },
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
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.hisab_grand_total), style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = MathAndFormat.formatIndianRupees(totals[2]),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "${stringResource(R.string.hisab_entries_count, biltis.size)} · ${MathAndFormat.formatIndianNumber(totals[0])} peti · ${MathAndFormat.formatIndianNumber(totals[1])} kg",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Button(
                                onClick = onSeeEntriesInBikri,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 6.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.List, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_see_entries))
                            }
                        }
                    }
                }
                items(biltis, key = { it.biltiId }) { b ->
                    val s = state.summariesById[b.biltiId] ?: return@items
                    BiltiListCard(bilti = b, summary = s, onClick = { onOpenBilti(b.biltiId) })
                }
            }
        }
    }
}
