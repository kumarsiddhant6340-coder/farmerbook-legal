package `in`.farmerbook.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.farmerbook.app.R
import `in`.farmerbook.app.data.local.BiltiEntityMapper
import `in`.farmerbook.app.data.local.EntityTypes
import `in`.farmerbook.app.data.local.Phase5EntityMapper
import `in`.farmerbook.app.data.local.SyncQueueEntity
import `in`.farmerbook.app.domain.SheetRowWriter
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens

@Composable
fun SyncStatusBanner(
    pendingDataCount: Int,
    failedDataCount: Int,
    conflictCount: Int,
    pendingPhotoCount: Int,
    isSyncing: Boolean,
    isOnline: Boolean,
    onSyncNow: () -> Unit,
    onReviewConflict: () -> Unit,
) {
    val hasAnything = isSyncing || pendingDataCount > 0 || conflictCount > 0 || pendingPhotoCount > 0
    if (!hasAnything) return

    val statusColors = FarmerBookThemeTokens.status
    val bgColor = when {
        conflictCount > 0 || failedDataCount > 0 -> MaterialTheme.colorScheme.errorContainer
        !isOnline || pendingDataCount > 0 -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val fgColor = when {
        conflictCount > 0 || failedDataCount > 0 -> MaterialTheme.colorScheme.onErrorContainer
        !isOnline || pendingDataCount > 0 -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        color = bgColor,
        modifier = Modifier.fillMaxWidth().testTag("sync_status_banner"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                when {
                    isSyncing -> CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = fgColor,
                        strokeWidth = 2.dp,
                    )
                    conflictCount > 0 || failedDataCount > 0 -> Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(18.dp),
                    )
                    !isOnline -> Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(18.dp),
                    )
                    pendingDataCount > 0 -> Icon(
                        imageVector = Icons.Outlined.CloudUpload,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(18.dp),
                    )
                    else -> Icon(
                        imageVector = Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(18.dp),
                    )
                }

                val text = when {
                    conflictCount > 0 -> stringResource(R.string.sync_banner_conflict, conflictCount)
                    isSyncing -> stringResource(R.string.sync_banner_syncing)
                    failedDataCount > 0 -> stringResource(R.string.sync_banner_failed, failedDataCount)
                    !isOnline && pendingDataCount > 0 -> stringResource(R.string.sync_banner_offline_pending, pendingDataCount)
                    pendingDataCount > 0 -> stringResource(R.string.sync_banner_pending, pendingDataCount)
                    else -> stringResource(R.string.sync_banner_photos_pending, pendingPhotoCount)
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    color = fgColor,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (conflictCount > 0) {
                TextButton(
                    onClick = onReviewConflict,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("sync_review_conflict_btn"),
                ) {
                    Text(stringResource(R.string.sync_action_review_conflict), color = fgColor, fontWeight = FontWeight.ExtraBold)
                }
            } else if (!isSyncing && (pendingDataCount > 0 || failedDataCount > 0 || pendingPhotoCount > 0)) {
                TextButton(
                    onClick = onSyncNow,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("sync_now_btn"),
                ) {
                    Text(stringResource(R.string.sync_action_sync_now), color = fgColor, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
    // Keep unused warning reference clean
    statusColors.warning
}

@Composable
fun ConflictResolutionDialog(
    conflict: SyncQueueEntity,
    onKeepLocal: () -> Unit,
    onKeepSheet: () -> Unit,
    onDismiss: () -> Unit,
) {
    val localSummary = when (conflict.entityType) {
        EntityTypes.KHARCHA -> Phase5EntityMapper.kharchaFromJson(conflict.payloadJson)?.let { SheetRowWriter.summarizeKharchaForLog(it) }
        EntityTypes.STOCK -> Phase5EntityMapper.stockFromJson(conflict.payloadJson)?.let { SheetRowWriter.summarizeStockForLog(it) }
        else -> BiltiEntityMapper.biltiFromJson(conflict.payloadJson)?.let { SheetRowWriter.summarizeBiltiForLog(it) }
    } ?: "—"
    val remoteSummary = when (conflict.entityType) {
        EntityTypes.KHARCHA -> Phase5EntityMapper.kharchaFromJson(conflict.remoteSnapshotJson)?.let { SheetRowWriter.summarizeKharchaForLog(it) }
        EntityTypes.STOCK -> Phase5EntityMapper.stockFromJson(conflict.remoteSnapshotJson)?.let { SheetRowWriter.summarizeStockForLog(it) }
        else -> BiltiEntityMapper.biltiFromJson(conflict.remoteSnapshotJson)?.let { SheetRowWriter.summarizeBiltiForLog(it) }
    } ?: "—"
    val statusColors = FarmerBookThemeTokens.status

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = statusColors.warning) },
        title = { Text(stringResource(R.string.conflict_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.conflict_local_label, conflict.targetRev),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = localSummary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.conflict_remote_label, conflict.remoteRev),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = remoteSummary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onKeepLocal,
                modifier = Modifier.testTag("conflict_keep_mine_btn"),
            ) { Text(stringResource(R.string.conflict_keep_mine)) }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onKeepSheet,
                modifier = Modifier.testTag("conflict_keep_sheet_btn"),
            ) { Text(stringResource(R.string.conflict_keep_sheet)) }
        },
    )
}

@Composable
fun LogoutPendingWarningDialog(
    pendingCount: Int,
    onConfirmLogout: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.logout_pending_title, pendingCount)) },
        text = { Text(stringResource(R.string.logout_pending_body, pendingCount)) },
        confirmButton = {
            Button(
                onClick = onConfirmLogout,
                modifier = Modifier.testTag("logout_confirm_anyway_btn"),
            ) {
                Text(stringResource(R.string.logout_anyway))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.testTag("logout_stay_btn"),
            ) {
                Spacer(modifier = Modifier.width(2.dp))
                Text(stringResource(R.string.logout_stay))
            }
        },
    )
}

@Composable
fun AccountDeleteConfirmDialog(
    pendingCount: Int,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.account_delete_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.account_delete_confirm_body))
                if (pendingCount > 0) {
                    Text(
                        text = stringResource(R.string.account_delete_pending_warning, pendingCount),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onContinue,
                modifier = Modifier.testTag("account_delete_confirm_btn"),
            ) {
                Text(stringResource(R.string.account_delete_confirm_btn))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.testTag("account_delete_cancel_btn"),
            ) {
                Text(stringResource(R.string.account_delete_cancel_btn))
            }
        },
    )
}

@Composable
fun AccountDeleteDriveChoiceDialog(
    onKeepInDrive: () -> Unit,
    onTrashDriveFiles: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(stringResource(R.string.account_delete_drive_title)) },
        text = { Text(stringResource(R.string.account_delete_drive_body)) },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onKeepInDrive,
                    modifier = Modifier.fillMaxWidth().testTag("account_delete_keep_drive_btn"),
                ) {
                    Text(stringResource(R.string.account_delete_drive_keep_default))
                }
                OutlinedButton(
                    onClick = onTrashDriveFiles,
                    modifier = Modifier.fillMaxWidth().testTag("account_delete_trash_drive_btn"),
                ) {
                    Text(
                        text = stringResource(R.string.account_delete_drive_trash),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
    )
}
