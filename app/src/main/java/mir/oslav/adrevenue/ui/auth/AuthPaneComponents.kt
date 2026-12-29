package mir.oslav.adrevenue.ui.auth

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.BuildConfig
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.auth.GoogleSignInMethod
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind
import mir.oslav.adrevenue.ui.UiMessageText

@Composable
internal fun SignInStep(
    modifier: Modifier = Modifier,
    state: AuthUiState,
    onSignInClick: (GoogleSignInMethod) -> Unit,
    onGalleryClick: () -> Unit,
    onBrowseGuides: () -> Unit,
) {
    val enabled = !state.isRestoring && state.operation == AuthOperation.Idle
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AuthTitle(title = stringResource(R.string.auth_title), subtitle = stringResource(R.string.auth_subtitle))
        when {
            state.isRestoring -> LoadingLabel(text = stringResource(R.string.auth_loading_cache))
            state.operation == AuthOperation.SigningIn -> LoadingLabel(
                text = stringResource(
                    if (state.signedInUser == null) R.string.auth_signing_in else R.string.auth_connecting_admob,
                ),
            )
            state.message != null -> FailureMessage(message = state.message)
        }
        if (BuildConfig.FLAVOR == "mock") {
            PrimaryActionButton(
                modifier = Modifier.testTag("auth-sign-in"),
                text = stringResource(R.string.auth_sign_in),
                onClick = { onSignInClick(GoogleSignInMethod.Button) },
                enabled = enabled,
            )
        } else {
            GoogleSignInButton(
                modifier = Modifier.testTag("auth-sign-in"),
                onClick = { onSignInClick(GoogleSignInMethod.Button) },
                enabled = enabled,
            )
        }
        if (state.message?.authRecovery?.offerAccountSheet == true) {
            TextButton(
                modifier = Modifier.align(Alignment.CenterHorizontally).testTag("auth-account-sheet"),
                onClick = { onSignInClick(GoogleSignInMethod.AccountSheet) },
                enabled = enabled,
            ) {
                Text(stringResource(R.string.auth_account_sheet), textAlign = TextAlign.Center)
            }
        }
        Text(
            modifier = Modifier.padding(top = 6.dp).semantics { heading() },
            text = stringResource(R.string.auth_explore),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Column {
                GuestAction(
                    icon = Icons.Outlined.AutoAwesome,
                    title = stringResource(R.string.auth_open_gallery),
                    enabled = enabled,
                    onClick = onGalleryClick,
                )
                HorizontalDivider(modifier = Modifier.padding(start = 54.dp, end = 16.dp))
                GuestAction(
                    icon = Icons.Outlined.AutoStories,
                    title = stringResource(R.string.search_browse),
                    enabled = enabled,
                    onClick = onBrowseGuides,
                )
            }
        }
    }
}

@Composable
private fun AuthTitle(modifier: Modifier = Modifier, title: String, subtitle: String?) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            modifier = Modifier.semantics { heading() },
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GuestAction(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    title: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon, contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        )
        Text(modifier = Modifier.weight(1f), text = title, style = MaterialTheme.typography.titleMedium)
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun AccountSelectionStep(
    modifier: Modifier = Modifier,
    state: AuthUiState,
    onAccountSelected: (String) -> Unit,
    onContinueClick: () -> Unit,
    onRetryClick: () -> Unit,
    onUseAnotherGoogleAccountClick: () -> Unit,
    onGalleryClick: () -> Unit,
) {
    val loading = state.operation == AuthOperation.LoadingAccounts
    val failed = state.message?.kind == UiMessageKind.LoadAccountsFailed
    val empty = !failed && state.accounts.isEmpty()
    val opening = state.operation == AuthOperation.OpeningDashboard
    val enabled = !state.isRestoring && state.operation == AuthOperation.Idle

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AuthTitle(
            title = stringResource(R.string.auth_accounts_title),
            subtitle = state.signedInUser?.id?.takeIf(String::isNotBlank)?.let {
                stringResource(R.string.auth_signed_in_as, it)
            },
        )
        when {
            loading -> AccountLoadingContent()
            failed || empty -> {
                AccountProblemCard(
                    title = stringResource(
                        if (failed) R.string.auth_load_accounts_failed_title else R.string.auth_no_account_title,
                    ),
                    body = stringResource(
                        state.message?.authRecovery?.message
                            ?: if (failed) R.string.auth_load_accounts_failed_body else R.string.auth_no_account_body,
                    ),
                    isFailure = failed,
                )
                PrimaryActionButton(
                    text = stringResource(if (failed) R.string.auth_try_again else R.string.auth_use_another_account),
                    onClick = if (failed) onRetryClick else onUseAnotherGoogleAccountClick,
                    enabled = enabled,
                )
            }
            else -> {
                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.accounts.forEach { account ->
                        AccountOptionCard(
                            account = account,
                            selected = account.name == state.selectedAccountName,
                            enabled = enabled,
                            onClick = { onAccountSelected(account.name) },
                        )
                    }
                }
                state.message?.let { message -> FailureMessage(message = message) }
                PrimaryActionButton(
                    modifier = Modifier.testTag("auth-continue"),
                    text = stringResource(if (opening) R.string.auth_opening_dashboard else R.string.auth_continue),
                    onClick = onContinueClick,
                    enabled = state.selectedAccountName != null && enabled,
                    showProgress = opening,
                )
            }
        }
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!loading) {
                TextButton(onClick = if (empty) onRetryClick else onUseAnotherGoogleAccountClick, enabled = enabled) {
                    Text(
                        text = stringResource(if (empty) R.string.auth_try_again else R.string.auth_use_another_account),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            TextButton(onClick = onGalleryClick, enabled = enabled) {
                Text(text = stringResource(R.string.auth_open_gallery), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun AuthDisclaimer(modifier: Modifier = Modifier) {
    Text(
        modifier = modifier.fillMaxWidth(),
        text = stringResource(R.string.not_affiliated_with_google),
        style = MaterialTheme.typography.labelSmall,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AccountLoadingContent(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LoadingLabel(text = stringResource(R.string.auth_finding_accounts))
        repeat(times = 2) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(80.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {}
        }
    }
}

@Composable
private fun AccountProblemCard(
    title: String,
    body: String,
    isFailure: Boolean,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isFailure) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isFailure) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large,
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun AccountOptionCard(
    account: AdMobAccount,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        animationSpec = tween(durationMillis = 180),
        label = "account-container",
    )
    val outlineColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(durationMillis = 180),
        label = "account-outline",
    )
    val outlineWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = tween(durationMillis = 180),
        label = "account-outline-width",
    )
    val publisherId = account.publisherId.ifBlank { account.name }
    val metadata = stringResource(
        id = R.string.auth_account_metadata,
        account.currencyCode,
        account.reportingTimeZone,
    )
    val accessibilityLabel = stringResource(
        id = R.string.auth_account_accessibility,
        publisherId,
        account.currencyCode,
        account.reportingTimeZone,
    )
    val selectionState = stringResource(
        id = if (selected) R.string.auth_account_selected
        else R.string.auth_account_not_selected,
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 80.dp)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = accessibilityLabel
                stateDescription = selectionState
            },
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        border = BorderStroke(outlineWidth, outlineColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = publisherId,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                Text(
                    text = metadata,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun FailureMessage(
    modifier: Modifier = Modifier,
    message: UiMessage,
) {
    val error = remember { BringIntoViewRequester() }
    LaunchedEffect(error, message) { error.bringIntoView() }
    Surface(
        modifier = modifier.fillMaxWidth().bringIntoViewRequester(error)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        val text = message.authRecovery?.message
        if (text != null) {
            Text(
                modifier = Modifier.padding(16.dp),
                text = stringResource(text),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            UiMessageText(
                modifier = Modifier.padding(16.dp),
                message = message,
                color = LocalContentColor.current,
            )
        }
    }
}

@Composable
private fun LoadingLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GoogleSignInButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val containerColor = if (darkTheme) Color(0xFF131314) else Color.White
    val contentColor = if (darkTheme) Color(0xFFE3E3E3) else Color(0xFF1F1F1F)
    val borderColor = if (darkTheme) Color(0xFF8E918F) else Color(0xFF747775)

    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.62f),
            disabledContentColor = contentColor.copy(alpha = 0.62f),
        ),
        border = BorderStroke(1.dp, borderColor),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_logo_google),
            contentDescription = null,
            modifier = Modifier.size(40.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.auth_sign_in),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showProgress: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) {
        if (showProgress) {
            CircularProgressIndicator(
                modifier = Modifier.size(size = 20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                strokeWidth = 2.dp,
            )
            Spacer(modifier = Modifier.width(width = 10.dp))
        }
        Text(text = text, textAlign = TextAlign.Center)
    }
}
