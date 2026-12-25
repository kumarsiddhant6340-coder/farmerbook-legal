package `in`.farmerbook.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import `in`.farmerbook.app.R
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.ui.components.BiltiListCard
import `in`.farmerbook.app.ui.components.DateFilterChipRow
import `in`.farmerbook.app.ui.components.EmptyStateCard
import `in`.farmerbook.app.ui.components.FarmerBookDatePickerDialog
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import `in`.farmerbook.app.ui.viewmodel.DateFilterMode
import `in`.farmerbook.app.ui.viewmodel.FarmerBookUiState
import java.math.BigDecimal
import java.time.LocalDate

@Composable
fun HomeScreen(
    state: FarmerBookUiState,
    onSelectDateMode: (DateFilterMode, LocalDate?, LocalDate?) -> Unit,
    onOpenBiltiDetail: (String) -> Unit,
    onOpenPendingAmounts: () -> Unit,
    onOpenNewBilti: () -> Unit,
) {
    val statusColors = FarmerBookThemeTokens.status
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }
    var tempStart by remember { mutableStateOf(state.homeCustomStart ?: state.today.minusDays(30)) }

    if (pickingStartDate) {
        FarmerBookDatePickerDialog(
            initialDate = tempStart,
            onDateSelected = {
                tempStart = it
                pickingStartDate = false
                pickingEndDate = true
            },
            onDismiss = { pickingStartDate = false },
        )
    }
    if (pickingEndDate) {
        FarmerBookDatePickerDialog(
            initialDate = state.homeCustomEnd ?: state.today,
            onDateSelected = { end ->
                pickingEndDate = false
                val start = if (tempStart.isAfter(end)) end else tempStart
                onSelectDateMode(DateFilterMode.CUSTOM, start, end)
            },
            onDismiss = { pickingEndDate = false },
        )
    }

    val filtered = state.homeFilteredBiltis
    val totals = remember(filtered, state.summariesById) {
        var bikri = BigDecimal.ZERO
        var mila = BigDecimal.ZERO
        var baaki = BigDecimal.ZERO
        var wajan = BigDecimal.ZERO
        var pendingBiltis = 0
        for (b in filtered) {
            val s = state.summariesById[b.biltiId] ?: continue
            bikri = bikri.add(s.totalRakam)
            mila = mila.add(s.parapat)
            baaki = baaki.add(s.baaki)
            wajan = wajan.add(s.totalWajan)
            if (s.pendingAmountLineCount > 0) pendingBiltis++
        }
        HomeTotals(bikri, mila, baaki, wajan, pendingBiltis)
    }

    val todayStats = remember(state.activeBiltis, state.summariesById, state.today) {
        var count = 0
        var amount = BigDecimal.ZERO
        for (b in state.activeBiltis) {
            if (b.dinak == state.today) {
                count++
                amount = amount.add(state.summariesById[b.biltiId]?.totalRakam ?: BigDecimal.ZERO)
            }
        }
        count to amount
    }

    val recentFive = remember(state.activeBiltis) { state.activeBiltis.take(5) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .testTag("home_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DateFilterChipRow(
                    selectedMode = state.homeDateMode,
                    onSelect = { onSelectDateMode(it, null, null) },
                    onPickCustom = { pickingStartDate = true },
                )
            }

            // Hero total card (Kul Bikri + Mila / Baaki / Wajan)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.86f),
                                )
                            )
                        )
                        .padding(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column {
                            Text(
                                text = stringResource(R.string.home_total_bikri),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                            )
                            Text(
                                text = MathAndFormat.formatIndianRupees(totals.bikri),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MiniHeroTile(
                                label = stringResource(R.string.home_received),
                                value = MathAndFormat.formatIndianRupees(totals.mila),
                                modifier = Modifier.weight(1f),
                            )
                            MiniHeroTile(
                                label = if (totals.baaki < BigDecimal.ZERO) stringResource(R.string.status_advance)
                                else stringResource(R.string.home_due),
                                value = MathAndFormat.formatIndianRupees(totals.baaki.abs()),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.home_total_weight),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Text(
                                    text = "${MathAndFormat.formatIndianNumber(totals.wajan)} kg",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }
            }

            // Today card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = stringResource(R.string.home_today_card_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.home_today_entries, todayStats.first),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = MathAndFormat.formatIndianRupees(todayStats.second),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Pending amount alert
            if (totals.pendingBiltis > 0) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenPendingAmounts)
                            .testTag("home_pending_alert"),
                        colors = CardDefaults.cardColors(containerColor = statusColors.warningContainer),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = statusColors.warning,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.home_pending_alert_title, totals.pendingBiltis),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = statusColors.warning,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = stringResource(R.string.home_pending_alert_action),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = statusColors.warning,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = statusColors.warning,
                            )
                        }
                    }
                }
            }

            // Last 5 entries
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.home_recent_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (recentFive.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = stringResource(R.string.home_empty_title),
                        body = stringResource(R.string.home_empty_body),
                        ctaText = stringResource(R.string.empty_bikri_cta),
                        onCtaClick = onOpenNewBilti,
                    )
                }
            } else {
                items(recentFive, key = { it.biltiId }) { bilti ->
                    val summary = state.summariesById[bilti.biltiId] ?: return@items
                    BiltiListCard(
                        bilti = bilti,
                        summary = summary,
                        onClick = { onOpenBiltiDetail(bilti.biltiId) },
                    )
                }
            }
        }
    }
}

private data class HomeTotals(
    val bikri: BigDecimal,
    val mila: BigDecimal,
    val baaki: BigDecimal,
    val wajan: BigDecimal,
    val pendingBiltis: Int,
)

@Composable
private fun MiniHeroTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
