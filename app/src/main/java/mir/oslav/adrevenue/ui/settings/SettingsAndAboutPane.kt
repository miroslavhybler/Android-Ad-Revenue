package mir.oslav.adrevenue.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mir.oslav.adrevenue.BuildConfig
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.SignedInUser
import mir.oslav.adrevenue.data.settings.AppMode
import mir.oslav.adrevenue.data.settings.AppSettings
import mir.oslav.adrevenue.ui.LocalAppSettings
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI

@Composable
internal fun settingsBackground() = with(MaterialTheme.colorScheme) {
    if (surface.luminance() < 0.5f) surface else surfaceContainer
}

@Composable
internal fun settingsCardColor() = with(MaterialTheme.colorScheme) {
    if (surface.luminance() < 0.5f) surfaceContainer else surfaceContainerLowest
}

@Composable
fun SettingsAndAboutPane(
    viewModel: SettingsViewModel,
    onSignOut: () -> Unit,
    onReconnect: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val account by viewModel.uiState.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()

    SettingsAndAboutPaneImpl(
        account = account,
        onBack = onBack,
        settings = LocalAppSettings.current,
        onAccountSelected = viewModel::selectAccount,
        onSignOut = onSignOut,
        onReconnect = onReconnect,
        onAppMode = viewModel::setAppMode,
        onDynamicColors = viewModel::setDynamicColors,
        onLocalCache = viewModel::setLocalCache,
    )
    if (saveFailed) {
        AlertDialog(
            onDismissRequest = viewModel::dismissSaveError,
            text = { Text(text = stringResource(R.string.settings_save_failed)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissSaveError) { Text(text = stringResource(android.R.string.ok)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsAndAboutPaneImpl(
    account: AccountUiState,
    onBack: (() -> Unit)?,
    settings: AppSettings,
    onAccountSelected: (String) -> Unit,
    onSignOut: () -> Unit,
    onReconnect: () -> Unit,
    onAppMode: (AppMode) -> Unit,
    onDynamicColors: (Boolean) -> Unit,
    onLocalCache: (Boolean) -> Unit,
) {
    var confirmingSignOut by rememberSaveable(account.signedInUser?.id) { mutableStateOf(false) }
    if (account.signedInUser != null && confirmingSignOut) {
        SettingsConfirmation(
            title = stringResource(R.string.account_sign_out_title),
            message = stringResource(R.string.account_sign_out_effect),
            action = stringResource(R.string.home_sign_out),
            actionTag = "account-confirm-sign-out",
            cancelTag = "account-cancel-sign-out",
            onDismiss = { confirmingSignOut = false },
            onConfirm = onSignOut,
        )
    }

    Scaffold(
        containerColor = settingsBackground(),
        topBar = {
            if (onBack != null) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = settingsBackground()),
                    title = { SettingsTitle() },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("about-back")) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.settings_back_home),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            // Let sections share wide screens while allowing enlarged text to reflow.
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 340.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                modifier = Modifier.widthIn(max = 1000.dp).fillMaxSize().testTag("settings-list"),
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Put the requested section first, even when a tall window fits the whole grid.
                if (onBack != null) {
                    aboutSections()
                } else {
                    item(key = "title", span = { GridItemSpan(maxLineSpan) }) { SettingsTitle() }
                }
                item(key = "account") {
                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle(
                                modifier = Modifier.weight(1f),
                                text = stringResource(R.string.account_google_account),
                            )
                            if (account.signedInUser != null) {
                                TextButton(
                                    modifier = Modifier.testTag("account-sign-out"),
                                    onClick = { confirmingSignOut = true },
                                ) {
                                    Text(text = stringResource(R.string.home_sign_out))
                                }
                            }
                        }
                        AccountCard(state = account, onReconnect = onReconnect, onAccountSelected = onAccountSelected)
                    }
                }
                item(key = "general") {
                    Column {
                        SectionTitle(text = stringResource(R.string.settings_general))
                        GeneralSettings(
                            settings = settings,
                            onAppMode = onAppMode,
                            onDynamicColors = onDynamicColors,
                            onLocalCache = onLocalCache,
                        )
                    }
                }
                if (onBack == null) aboutSections()
                item(key = "disclaimer", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = stringResource(R.string.not_affiliated_with_google),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun LazyGridScope.aboutSections() {
    item(key = "about", span = { GridItemSpan(maxLineSpan) }) { AboutSummary() }
    item(key = "links") { SettingsLinks() }
    item(key = "legal") { LegalSettings() }
}

@Composable
private fun SettingsTitle(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.settings_title),
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun AboutSummary(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                    Icon(
                        imageVector = Icons.Outlined.Insights,
                        contentDescription = null,
                        modifier = Modifier.padding(12.dp).size(28.dp),
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Text(text = stringResource(R.string.settings_body), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
internal fun SectionTitle(modifier: Modifier = Modifier, text: String) {
    Text(
        modifier = modifier.padding(start = 4.dp, top = 14.dp, bottom = 14.dp).semantics { heading() },
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun AccountCard(
    modifier: Modifier = Modifier,
    state: AccountUiState,
    onReconnect: () -> Unit,
    onAccountSelected: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val user = state.signedInUser
    Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = settingsCardColor()) {
        Column {
            Row(
                modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(shape = CircleShape, color = colors.primaryContainer) {
                    Icon(
                        imageVector = Icons.Outlined.AccountCircle,
                        contentDescription = null,
                        modifier = Modifier.padding(8.dp),
                    )
                }
                Column {
                    Text(
                        text = user?.displayName ?: user?.id ?: stringResource(R.string.account_not_available),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (user?.displayName != null) {
                        Text(text = user.id, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (state.showReconnect) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            when {
                                !state.isOnline -> R.string.account_reconnect_offline
                                state.authorizing -> R.string.account_reconnecting
                                state.reconnectFailed -> R.string.account_reconnect_failed
                                else -> R.string.account_reconnect_explanation
                            },
                        ),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        modifier = Modifier.testTag("account-reconnect"),
                        onClick = onReconnect,
                        enabled = state.isOnline && !state.authorizing,
                    ) {
                        Text(text = stringResource(R.string.account_reconnect))
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            if (state.accounts.size > 1) {
                PublisherChoices(state = state, onAccountSelected = onAccountSelected)
            } else {
                Row(
                    modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        modifier = Modifier.padding(8.dp),
                        imageVector = Icons.Outlined.Business,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                    )
                    val account = state.selectedAccount
                    if (account == null) {
                        Text(text = stringResource(R.string.account_no_account))
                    } else {
                        PublisherInfo(account = account)
                    }
                }
            }
        }
    }
}

@Composable
private fun PublisherChoices(
    modifier: Modifier = Modifier,
    state: AccountUiState,
    onAccountSelected: (String) -> Unit,
) {
    Column(modifier = modifier.selectableGroup().padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.account_switch_publisher),
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
            )
            if (state.isSelectingAccount) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }
        val status = when {
            !state.isOnline -> R.string.account_switch_offline
            state.showReconnect -> R.string.account_switch_reconnect
            state.selectionFailed -> R.string.account_switch_failed
            else -> null
        }
        if (status != null) {
            Text(
                text = stringResource(status),
                modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.accounts.forEach { account ->
            val selected = account.name == state.selectedAccountName
            Row(
                modifier = Modifier.fillMaxWidth().selectable(
                    selected = selected,
                    enabled = state.canSelectAccount,
                    role = Role.RadioButton,
                    onClick = { onAccountSelected(account.name) },
                ).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(
                    modifier = Modifier.padding(8.dp),
                    selected = selected,
                    enabled = state.canSelectAccount,
                    onClick = null,
                )
                PublisherInfo(account = account)
            }
        }
    }
}

@Composable
private fun PublisherInfo(modifier: Modifier = Modifier, account: AdMobAccount) {
    val description = stringResource(
        R.string.auth_account_accessibility, account.publisherId, account.currencyCode, account.reportingTimeZone,
    )
    Column(modifier = modifier.semantics { contentDescription = description }) {
        Text(text = account.publisherId, style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(R.string.account_metadata, account.currencyCode, account.reportingTimeZone),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SettingsConfirmation(
    title: String,
    message: String,
    action: String,
    actionTag: String,
    cancelTag: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(modifier = Modifier.verticalScroll(rememberScrollState()), text = message) },
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag(actionTag),
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            ) {
                Text(text = action, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(modifier = Modifier.testTag(cancelTag), onClick = onDismiss) {
                Text(text = stringResource(R.string.account_cancel))
            }
        },
    )
}

@PreviewUI
@Composable
private fun SettingsAndAboutPanePreview() {
    SettingsPreviewContent(onBack = null)
}

@PreviewUI
@Composable
private fun AboutShortcutPreview() {
    SettingsPreviewContent(onBack = {})
}

@Composable
private fun SettingsPreviewContent(onBack: (() -> Unit)?) {
    PreviewContainer {
        SettingsAndAboutPaneImpl(
            onBack = onBack,
            account = AccountUiState(
                snapshot = CachedAdMobSnapshot(
                    signedInUser = SignedInUser(id = "developer@example.com", displayName = "Developer"),
                    accounts = listOf(AdMobAccount("accounts/demo", "pub-demo", "America/Los_Angeles", "USD")),
                    selectedAccountName = "accounts/demo",
                ),
                isOnline = true,
            ),
            settings = AppSettings(),
            onAccountSelected = {},
            onSignOut = {},
            onReconnect = {},
            onAppMode = {},
            onDynamicColors = {},
            onLocalCache = {},
        )
    }
}
