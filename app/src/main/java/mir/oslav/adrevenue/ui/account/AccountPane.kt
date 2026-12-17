package mir.oslav.adrevenue.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.SignedInUser
import mir.oslav.adrevenue.ui.AdRevenueTheme
import mir.oslav.adrevenue.ui.PreviewUI

@Composable
fun AccountPane(
    onSignOut: () -> Unit,
    onReconnect: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle()

    AccountPaneImpl(
        state = state.value,
        onAccountSelected = viewModel::selectAccount,
        onSignOut = onSignOut,
        onReconnect = onReconnect,
        modifier = modifier,
    )
}

@Composable
private fun AccountPaneImpl(
    state: AccountUiState,
    onAccountSelected: (String) -> Unit,
    onSignOut: () -> Unit,
    onReconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val signedInUser = state.signedInUser
    var confirmingSignOut by rememberSaveable(signedInUser?.id) { mutableStateOf(false) }
    if (signedInUser != null && confirmingSignOut) {
        AlertDialog(
            onDismissRequest = { confirmingSignOut = false },
            title = { Text(text = stringResource(R.string.account_sign_out_title)) },
            text = {
                Text(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    text = stringResource(R.string.account_sign_out_effect),
                )
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("account-confirm-sign-out"),
                    onClick = {
                        confirmingSignOut = false
                        onSignOut()
                    },
                ) {
                    Text(text = stringResource(R.string.home_sign_out), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    modifier = Modifier.testTag("account-cancel-sign-out"),
                    onClick = { confirmingSignOut = false },
                ) {
                    Text(text = stringResource(R.string.account_cancel))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.account_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
            )
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                top = paddingValues.calculateTopPadding() + 16.dp,
                end = 20.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(space = 16.dp),
        ) {
            item(key = "identity") {
                Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                    Text(
                        text = stringResource(id = R.string.account_google_account),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Card(modifier = Modifier.fillMaxWidth()) {
                        ListItem(
                            supportingContent = signedInUser?.displayName?.let {
                                { Text(text = signedInUser.id) }
                            },
                        ) {
                            Text(
                                text = signedInUser?.displayName
                                    ?: signedInUser?.id
                                    ?: stringResource(id = R.string.account_not_available),
                            )
                        }
                    }
                    if (state.showReconnect) {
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
                    }
                    if (signedInUser != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (state.showReconnect) {
                                Button(
                                    modifier = Modifier.testTag("account-reconnect"),
                                    onClick = onReconnect,
                                    enabled = state.isOnline && !state.authorizing,
                                ) {
                                    Text(text = stringResource(R.string.account_reconnect))
                                }
                            }
                            OutlinedButton(
                                modifier = Modifier.testTag("account-sign-out"),
                                onClick = { confirmingSignOut = true },
                            ) {
                                Text(text = stringResource(R.string.home_sign_out))
                            }
                        }
                    }
                }
            }

            item(key = "publisher") {
                Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                    Text(
                        text = stringResource(id = R.string.account_admob_account),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Card(modifier = Modifier.fillMaxWidth()) {
                        state.selectedAccount?.let { account ->
                            Column {
                                ListItem(
                                    overlineContent = {
                                        Text(text = stringResource(id = R.string.account_publisher_id))
                                    },
                                ) {
                                    Text(text = account.publisherId)
                                }
                                HorizontalDivider()
                                ListItem(
                                    overlineContent = {
                                        Text(text = stringResource(id = R.string.account_currency))
                                    },
                                ) {
                                    Text(text = account.currencyCode)
                                }
                                HorizontalDivider()
                                ListItem(
                                    overlineContent = {
                                        Text(text = stringResource(id = R.string.account_reporting_time_zone))
                                    },
                                ) {
                                    Text(text = account.reportingTimeZone)
                                }
                            }
                        } ?: ListItem(
                            content = {
                                Text(text = stringResource(id = R.string.account_no_account))
                            },
                        )
                    }
                }
            }

            if (state.accounts.size > 1) {
                item(key = "switch-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(weight = 1f),
                            verticalArrangement = Arrangement.spacedBy(space = 2.dp),
                        ) {
                            Text(
                                text = stringResource(id = R.string.account_switch_publisher),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val status = when {
                                !state.isOnline -> R.string.account_switch_offline
                                state.showReconnect -> R.string.account_switch_reconnect
                                state.selectionFailed -> R.string.account_switch_failed
                                else -> null
                            }
                            if (status != null) {
                                Text(
                                    text = stringResource(id = status),
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (state.isSelectingAccount) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(size = 24.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                }

                item(key = "switch-options") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            state.accounts.forEachIndexed { index, account ->
                                val selected = account.name == state.selectedAccountName
                                val enabled = state.canSelectAccount

                                ListItem(
                                    selected = selected,
                                    onClick = { onAccountSelected(account.name) },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = enabled,
                                    supportingContent = {
                                        Text(
                                            text = stringResource(
                                                id = R.string.account_metadata,
                                                account.currencyCode,
                                                account.reportingTimeZone,
                                            ),
                                        )
                                    },
                                    leadingContent = {
                                        RadioButton(
                                            selected = selected,
                                            onClick = null,
                                            enabled = enabled,
                                        )
                                    },
                                ) {
                                    Text(text = account.publisherId)
                                }
                                if (index != state.accounts.lastIndex) {
                                    HorizontalDivider()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@PreviewUI
@Composable
private fun AccountPanePreview() {
    AdRevenueTheme {
        AccountPaneImpl(
            state = AccountUiState(
                snapshot = CachedAdMobSnapshot(
                    signedInUser = SignedInUser(
                        id = "JohnDoe@google.com",
                        displayName = "John Doe",
                    ),
                    accounts = listOf(
                        AdMobAccount(
                            name = "accounts/pub-9876543210987654",
                            publisherId = "pub-9876543210987654",
                            reportingTimeZone = "America/Los_Angeles",
                            currencyCode = "USD",
                        ),
                        AdMobAccount(
                            name = "accounts/pub-1234567890123456",
                            publisherId = "pub-1234567890123456",
                            reportingTimeZone = "Europe/Prague",
                            currencyCode = "CZK",
                        ),
                    ),
                    selectedAccountName = "accounts/pub-1234567890123456",
                ),
                isOnline = true,
            ),
            onAccountSelected = {},
            onSignOut = {},
            onReconnect = {},
        )
    }
}
