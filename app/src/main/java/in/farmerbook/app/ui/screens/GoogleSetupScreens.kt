package `in`.farmerbook.app.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import `in`.farmerbook.app.R
import `in`.farmerbook.app.data.google.DriveSheetCandidate
import `in`.farmerbook.app.ui.theme.FarmerBookThemeTokens
import `in`.farmerbook.app.ui.viewmodel.RealSheetFlowState

@Composable
fun SheetBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.testTag("sheet_badge"),
        color = MaterialTheme.colorScheme.primary,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = stringResource(R.string.sheet_connected_badge),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * Renders the appropriate dialog/overlay/full-screen state for Google Login,
 * Drive permission pre-prompt, Sheet discovery, picker, trash, or creation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleSetupOverlay(
    flowState: RealSheetFlowState,
    onConfirmDrivePermission: () -> Unit,
    onRetryDrivePermission: () -> Unit,
    onRetrySignIn: () -> Unit,
    onRetrySearch: () -> Unit,
    onCreateNewSheet: (businessName: String, allowCreateWhenTrashed: Boolean) -> Unit,
    onPickSheet: (DriveSheetCandidate) -> Unit,
    onSwitchToDemo: () -> Unit,
    onCancelToOnboarding: () -> Unit,
    onDismissDialog: () -> Unit,
) {
    val statusColors = FarmerBookThemeTokens.status

    when (flowState) {
        RealSheetFlowState.Idle,
        RealSheetFlowState.Connected,
        -> Unit

        RealSheetFlowState.MissingClientId -> {
            AlertDialog(
                onDismissRequest = onDismissDialog,
                icon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                title = { Text(stringResource(R.string.onboarding_google_phase3_title)) },
                text = { Text(stringResource(R.string.auth_client_id_missing)) },
                confirmButton = {
                    Button(
                        onClick = onSwitchToDemo,
                        modifier = Modifier.testTag("missing_client_id_demo_btn"),
                    ) { Text(stringResource(R.string.onboarding_try_demo)) }
                },
                dismissButton = {
                    TextButton(onClick = onDismissDialog) { Text(stringResource(R.string.action_ok)) }
                },
            )
        }

        RealSheetFlowState.NeedsDriveExplainer -> {
            AlertDialog(
                onDismissRequest = onCancelToOnboarding,
                icon = {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                title = { Text(stringResource(R.string.auth_drive_permission_title)) },
                text = {
                    Text(
                        text = stringResource(R.string.drive_permission_explainer),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onConfirmDrivePermission,
                        modifier = Modifier.testTag("drive_explainer_allow_btn"),
                    ) { Text(stringResource(R.string.auth_allow_drive)) }
                },
                dismissButton = {
                    TextButton(
                        onClick = onCancelToOnboarding,
                        modifier = Modifier.testTag("drive_explainer_cancel_btn"),
                    ) { Text(stringResource(R.string.action_cancel)) }
                },
            )
        }

        RealSheetFlowState.SigningIn -> {
            SetupStatusScaffold(
                title = stringResource(R.string.onboarding_google_phase3_title),
                message = stringResource(R.string.auth_signing_in),
                isLoading = true,
            )
        }

        RealSheetFlowState.SearchingSheets -> {
            SetupStatusScaffold(
                title = stringResource(R.string.onboarding_google_phase3_title),
                message = stringResource(R.string.sheet_searching),
                isLoading = true,
            )
        }

        RealSheetFlowState.CreatingSheet -> {
            SetupStatusScaffold(
                title = stringResource(R.string.sheet_setup_title),
                message = stringResource(R.string.sheet_creating),
                isLoading = true,
            )
        }

        RealSheetFlowState.ReadingSheet -> {
            SetupStatusScaffold(
                title = stringResource(R.string.onboarding_google_phase3_title),
                message = stringResource(R.string.sheet_reading),
                isLoading = true,
            )
        }

        is RealSheetFlowState.DriveDenied -> {
            SetupActionScaffold(
                title = stringResource(R.string.auth_drive_denied_title),
                message = resolveAuthReasonMessage(flowState.code, flowState.detail, fallbackRes = R.string.auth_drive_denied_body),
                errorCode = flowState.code,
                icon = Icons.Outlined.WarningAmber,
                iconTint = statusColors.warning,
                primaryLabel = stringResource(R.string.auth_retry_drive),
                primaryTestTag = "drive_denied_retry_btn",
                onPrimary = onRetryDrivePermission,
                secondaryLabel = stringResource(R.string.onboarding_try_demo),
                secondaryTestTag = "drive_denied_demo_btn",
                onSecondary = onSwitchToDemo,
                tertiaryLabel = stringResource(R.string.action_cancel),
                onTertiary = onCancelToOnboarding,
            )
        }

        is RealSheetFlowState.AuthFailed -> {
            SetupActionScaffold(
                title = stringResource(R.string.onboarding_google_phase3_title),
                message = resolveAuthReasonMessage(flowState.code, flowState.detail, fallbackRes = R.string.auth_login_failed),
                errorCode = flowState.code,
                icon = Icons.Outlined.WarningAmber,
                iconTint = statusColors.warning,
                primaryLabel = stringResource(R.string.action_retry),
                primaryTestTag = "auth_failed_retry_btn",
                onPrimary = onRetrySignIn,
                secondaryLabel = stringResource(R.string.onboarding_try_demo),
                secondaryTestTag = "auth_failed_demo_btn",
                onSecondary = onSwitchToDemo,
                tertiaryLabel = stringResource(R.string.action_cancel),
                onTertiary = onCancelToOnboarding,
            )
        }

        RealSheetFlowState.TokenExpired -> {
            SetupActionScaffold(
                title = stringResource(R.string.auth_drive_permission_title),
                message = stringResource(R.string.auth_token_expired),
                icon = Icons.Outlined.WarningAmber,
                iconTint = statusColors.warning,
                primaryLabel = stringResource(R.string.auth_retry_drive),
                primaryTestTag = "token_expired_retry_btn",
                onPrimary = onRetryDrivePermission,
                secondaryLabel = stringResource(R.string.settings_logout),
                secondaryTestTag = "token_expired_logout_btn",
                onSecondary = onCancelToOnboarding,
            )
        }

        RealSheetFlowState.ErrorNetwork -> {
            SetupActionScaffold(
                title = stringResource(R.string.onboarding_google_phase3_title),
                message = stringResource(R.string.sheet_error_network),
                icon = Icons.Filled.CloudOff,
                iconTint = statusColors.warning,
                primaryLabel = stringResource(R.string.sheet_retry_search),
                primaryTestTag = "network_retry_btn",
                onPrimary = onRetrySearch,
                secondaryLabel = stringResource(R.string.onboarding_try_demo),
                secondaryTestTag = "network_demo_btn",
                onSecondary = onSwitchToDemo,
                tertiaryLabel = stringResource(R.string.settings_logout),
                onTertiary = onCancelToOnboarding,
            )
        }

        is RealSheetFlowState.NeedsBusinessName -> {
            BusinessNameSetupScreen(
                defaultName = flowState.suggestedName,
                allowCreateWhenTrashed = flowState.allowCreateWhenTrashed,
                onCreate = { name -> onCreateNewSheet(name, flowState.allowCreateWhenTrashed) },
                onRetrySearch = onRetrySearch,
                onCancel = onCancelToOnboarding,
            )
        }

        is RealSheetFlowState.PickSheet -> {
            SheetPickerScreen(
                sheets = flowState.sheets,
                onPick = onPickSheet,
                onRetrySearch = onRetrySearch,
                onCancel = onCancelToOnboarding,
            )
        }

        is RealSheetFlowState.TrashedSheet -> {
            SetupActionScaffold(
                title = stringResource(R.string.sheet_trashed_title),
                message = stringResource(R.string.sheet_trashed_body, flowState.sheet.name),
                icon = Icons.Outlined.DeleteOutline,
                iconTint = statusColors.warning,
                primaryLabel = stringResource(R.string.sheet_retry_search),
                primaryTestTag = "trashed_retry_search_btn",
                onPrimary = onRetrySearch,
                secondaryLabel = stringResource(R.string.sheet_create_btn),
                secondaryTestTag = "trashed_create_new_btn",
                onSecondary = { onCreateNewSheet("FarmerBook", true) },
                tertiaryLabel = stringResource(R.string.settings_logout),
                onTertiary = onCancelToOnboarding,
            )
        }

        RealSheetFlowState.MissingOrRevoked -> {
            SetupActionScaffold(
                title = stringResource(R.string.sheet_missing_or_revoked_title),
                message = stringResource(R.string.sheet_missing_or_revoked_body),
                icon = Icons.Outlined.WarningAmber,
                iconTint = statusColors.warning,
                primaryLabel = stringResource(R.string.sheet_retry_search),
                primaryTestTag = "missing_retry_search_btn",
                onPrimary = onRetrySearch,
                secondaryLabel = stringResource(R.string.auth_retry_drive),
                secondaryTestTag = "missing_retry_drive_btn",
                onSecondary = onRetryDrivePermission,
                tertiaryLabel = stringResource(R.string.sheet_create_btn),
                onTertiary = { onCreateNewSheet("FarmerBook", false) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetupStatusScaffold(
    title: String,
    message: String,
    isLoading: Boolean,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { TopAppBar(title = { Text(title) }) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(48.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun resolveAuthReasonMessage(code: String, detail: String, fallbackRes: Int): String {
    val upper = code.uppercase()
    val base = when {
        upper.contains("DEVELOPER_ERROR") || upper.contains("(10)") -> stringResource(R.string.auth_err_dev_error)
        upper.contains("NO_CREDENTIAL") || upper.contains("TYPE_NO_CREDENTIAL") -> stringResource(R.string.auth_err_no_credential)
        upper.contains("NETWORK") || upper.contains("(7)") -> stringResource(R.string.auth_err_network)
        upper.contains("UNSUPPORTED") || upper.contains("PROVIDER_CONFIGURATION") -> stringResource(R.string.auth_err_unsupported)
        upper.contains("CONSENT_CANCELLED") || upper.contains("CONSENT_DATA_NULL") -> stringResource(R.string.auth_err_consent_cancelled)
        upper.contains("EMPTY_TOKEN") -> stringResource(R.string.auth_err_token_empty)
        else -> stringResource(fallbackRes)
    }
    return if (detail.isNotBlank()) {
        base + "\n\n" + stringResource(R.string.auth_err_detail_line, detail)
    } else {
        base
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetupActionScaffold(
    title: String,
    message: String,
    errorCode: String = "",
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    primaryLabel: String,
    primaryTestTag: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    secondaryTestTag: String = "",
    onSecondary: (() -> Unit)? = null,
    tertiaryLabel: String? = null,
    onTertiary: (() -> Unit)? = null,
) {
    val statusColors = FarmerBookThemeTokens.status
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, statusColors.cardBorder),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    if (errorCode.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("auth_error_code_chip"),
                        ) {
                            Text(
                                text = stringResource(R.string.auth_err_code_label, errorCode),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onPrimary,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(primaryTestTag),
                    ) {
                        Text(primaryLabel)
                    }
                    if (secondaryLabel != null && onSecondary != null) {
                        OutlinedButton(
                            onClick = onSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .then(if (secondaryTestTag.isNotEmpty()) Modifier.testTag(secondaryTestTag) else Modifier),
                        ) {
                            Text(secondaryLabel)
                        }
                    }
                    if (tertiaryLabel != null && onTertiary != null) {
                        TextButton(
                            onClick = onTertiary,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(tertiaryLabel)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BusinessNameSetupScreen(
    defaultName: String,
    allowCreateWhenTrashed: Boolean,
    onCreate: (String) -> Unit,
    onRetrySearch: () -> Unit,
    onCancel: () -> Unit,
) {
    var businessName by rememberSaveable(defaultName) { mutableStateOf(defaultName) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val statusColors = FarmerBookThemeTokens.status

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.sheet_setup_title)) }) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Card(
                modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, statusColors.cardBorder),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.TableChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = stringResource(R.string.sheet_setup_subtitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = businessName,
                        onValueChange = { businessName = it },
                        label = { Text(stringResource(R.string.sheet_business_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("sheet_business_name_input"),
                    )
                    Text(
                        text = stringResource(R.string.drive_permission_explainer),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            if (!submitted) {
                                submitted = true
                                onCreate(businessName.trim().ifBlank { "FarmerBook" })
                            }
                        },
                        enabled = !submitted,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("sheet_create_confirm_btn"),
                    ) {
                        Text(stringResource(R.string.sheet_create_btn))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = onRetrySearch, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.sheet_retry_search))
                        }
                        TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetPickerScreen(
    sheets: List<DriveSheetCandidate>,
    onPick: (DriveSheetCandidate) -> Unit,
    onRetrySearch: () -> Unit,
    onCancel: () -> Unit,
) {
    val statusColors = FarmerBookThemeTokens.status
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.sheet_picker_title)) }) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.sheet_picker_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                sheets.forEach { sheet ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .clickable { onPick(sheet) }
                            .testTag("pick_sheet_${sheet.fileId}"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sheet.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                if (sheet.modifiedTime.isNotBlank()) {
                                    Text(
                                        text = sheet.modifiedTime.take(10),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = onRetrySearch, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.sheet_retry_search))
                    }
                    TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        }
    }
}

@Composable
fun Phase3ReadOnlyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(stringResource(R.string.sheet_readonly_phase3_title)) },
        text = { Text(stringResource(R.string.sheet_readonly_phase3_body)) },
        confirmButton = {
            Button(onClick = onDismiss, modifier = Modifier.testTag("readonly_phase3_ok_btn")) {
                Text(stringResource(R.string.action_ok))
            }
        },
    )
}
