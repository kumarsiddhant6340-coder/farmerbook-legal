package `in`.farmerbook.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MoneyOff
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.farmerbook.app.R
import `in`.farmerbook.app.domain.JaanchIssue
import `in`.farmerbook.app.domain.JaanchIssueType
import `in`.farmerbook.app.ui.components.EmptyStateCard
import `in`.farmerbook.app.ui.components.StatusTag
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens

/**
 * Read-only audit screen surfacing all 6 JaanchEngine issue types:
 * PAISA_KHAALI, BILTI_NO_DOHRA, KUL_ALAG, AJEEB_TARIKH, GALAT_ANK, STOCK_MINUS.
 * NEVER auto-mutates user data — every card offers "Theek karo" jumping to the exact entry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JaanchScreen(
    issues: List<JaanchIssue>,
    onFixIssue: (JaanchIssue) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val statusColors = FarmerBookThemeTokens.status

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.jaanch_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("jaanch_back_btn")) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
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
                    .widthIn(max = 640.dp)
                    .testTag("jaanch_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Surface(
                        color = if (issues.isEmpty()) statusColors.okContainer else statusColors.warningContainer,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = if (issues.isEmpty()) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = if (issues.isEmpty()) statusColors.ok else statusColors.warning,
                                modifier = Modifier.size(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (issues.isEmpty()) {
                                        stringResource(R.string.jaanch_all_clean_title)
                                    } else {
                                        stringResource(R.string.jaanch_summary_issues, issues.size)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (issues.isEmpty()) statusColors.ok else statusColors.warning,
                                )
                                Text(
                                    text = stringResource(R.string.jaanch_read_only_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                if (issues.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = stringResource(R.string.jaanch_all_clean_title),
                            body = stringResource(R.string.jaanch_all_clean_body),
                        )
                    }
                } else {
                    items(
                        items = issues,
                        key = { "${it.type.name}|${it.recordId}|${it.detail}" },
                    ) { issue ->
                        JaanchIssueCard(
                            issue = issue,
                            onFix = { onFixIssue(issue) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JaanchIssueCard(
    issue: JaanchIssue,
    onFix: () -> Unit,
) {
    val statusColors = FarmerBookThemeTokens.status
    val meta = issueMeta(issue.type)
    val isCritical = issue.type == JaanchIssueType.KUL_ALAG ||
        issue.type == JaanchIssueType.GALAT_ANK ||
        issue.type == JaanchIssueType.STOCK_MINUS

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("jaanch_issue_${issue.type.name.lowercase()}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColors.cardBorder),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = meta.icon,
                        contentDescription = null,
                        tint = if (isCritical) statusColors.due else statusColors.warning,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(meta.titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                StatusTag(
                    text = issue.type.name.replace('_', ' '),
                    fg = if (isCritical) statusColors.due else statusColors.warning,
                    bg = if (isCritical) statusColors.dueContainer else statusColors.warningContainer,
                )
            }

            Text(
                text = stringResource(meta.descRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (issue.detail.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = issue.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = onFix,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("jaanch_fix_btn_${issue.recordId}"),
                ) {
                    Icon(Icons.Outlined.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.jaanch_fix_action))
                }
            }
        }
    }
}

private data class IssueMeta(
    val titleRes: Int,
    val descRes: Int,
    val icon: ImageVector,
)

private fun issueMeta(type: JaanchIssueType): IssueMeta = when (type) {
    JaanchIssueType.PAISA_KHAALI -> IssueMeta(
        R.string.jaanch_issue_paisa_khaali,
        R.string.jaanch_issue_paisa_khaali_desc,
        Icons.Outlined.MoneyOff,
    )
    JaanchIssueType.BILTI_NO_DOHRA -> IssueMeta(
        R.string.jaanch_issue_bilti_no_dohra,
        R.string.jaanch_issue_bilti_no_dohra_desc,
        Icons.Outlined.WarningAmber,
    )
    JaanchIssueType.KUL_ALAG -> IssueMeta(
        R.string.jaanch_issue_kul_alag,
        R.string.jaanch_issue_kul_alag_desc,
        Icons.Outlined.ErrorOutline,
    )
    JaanchIssueType.AJEEB_TARIKH -> IssueMeta(
        R.string.jaanch_issue_ajeeb_tarikh,
        R.string.jaanch_issue_ajeeb_tarikh_desc,
        Icons.Outlined.EventBusy,
    )
    JaanchIssueType.GALAT_ANK -> IssueMeta(
        R.string.jaanch_issue_galat_ank,
        R.string.jaanch_issue_galat_ank_desc,
        Icons.Outlined.Numbers,
    )
    JaanchIssueType.STOCK_MINUS -> IssueMeta(
        R.string.jaanch_issue_stock_minus,
        R.string.jaanch_issue_stock_minus_desc,
        Icons.Outlined.Inventory2,
    )
}
