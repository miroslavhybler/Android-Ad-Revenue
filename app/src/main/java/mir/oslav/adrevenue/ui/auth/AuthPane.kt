package mir.oslav.adrevenue.ui.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.auth.GoogleSignInMethod
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.SignedInUser
import mir.oslav.adrevenue.ui.AdRevenueTheme
import mir.oslav.adrevenue.ui.Destination
import mir.oslav.adrevenue.ui.ExternalLinks
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind

@Composable
fun AuthPane(
    onNavigate: (Destination) -> Unit,
    onSignInClick: (GoogleSignInMethod) -> Unit,
    onUseAnotherGoogleAccountClick: () -> Unit,
    onReauthorize: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.navigationEvents.collect { event ->
            when (event) {
                AuthNavigationEvent.Home -> onNavigate(Destination.Home)
            }
        }
    }

    AuthPaneImpl(
        state = state.value,
        onSignInClick = onSignInClick,
        onAccountSelected = viewModel::selectAccount,
        onContinueClick = { viewModel.continueToDashboard()?.let(onReauthorize) },
        onRetryClick = { viewModel.retryAccountLoading()?.let(onReauthorize) },
        onUseAnotherGoogleAccountClick = onUseAnotherGoogleAccountClick,
        onGalleryClick = { onNavigate(Destination.Gallery) },
        onBrowseGuides = { onNavigate(Destination.PublicGuides) },
        modifier = modifier,
    )
}

@Composable
private fun AuthPaneImpl(
    state: AuthUiState,
    onSignInClick: (GoogleSignInMethod) -> Unit,
    onAccountSelected: (String) -> Unit,
    onContinueClick: () -> Unit,
    onRetryClick: () -> Unit,
    onUseAnotherGoogleAccountClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onBrowseGuides: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(paddingValues = innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            val availableHeight = maxHeight
            // Reserve room for the controls and footer before sizing the optional illustration.
            val contentHeight = availableHeight / LocalDensity.current.fontScale.coerceAtLeast(1f)
            val artworkHeight = ((contentHeight - 480.dp) / 2).coerceIn(0.dp, 168.dp)
            fun showArtwork(step: AuthStep) = artworkHeight >= 56.dp && step == AuthStep.SignIn

            // Keep playback with this Auth entry across step changes and compact layouts.
            val artworkProgress = rememberEarningsEntrance(visible = showArtwork(state.step))
            AnimatedContent(
                targetState = state,
                contentKey = { it.step },
                transitionSpec = {
                    fadeIn(tween(durationMillis = 180)) togetherWith fadeOut(tween(durationMillis = 120))
                },
                label = "auth-step",
            ) { current ->
                val isSignIn = current.step == AuthStep.SignIn
                // Keep the list and actions in one viewport, even if the window is shorter
                // than the combined height of the header and buttons.
                Column(
                    modifier = Modifier.widthIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = availableHeight)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = if (isSignIn) {
                        Arrangement.spacedBy(8.dp)
                    } else {
                        Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                    },
                ) {
                    if (availableHeight >= 360.dp) {
                        AuthHeader(
                            step = current.step,
                            artworkProgress = if (showArtwork(current.step)) artworkProgress else null,
                            artworkHeight = artworkHeight,
                        )
                    }
                    when (current.step) {
                        AuthStep.SignIn -> {
                            // Bias the actions below center. Both gaps collapse before content scrolls.
                            Spacer(modifier = Modifier.weight(3f))
                            SignInStep(
                                state = current,
                                onSignInClick = onSignInClick,
                                onGalleryClick = onGalleryClick,
                                onBrowseGuides = onBrowseGuides,
                            )
                            Spacer(modifier = Modifier.weight(2f))
                        }
                        AuthStep.AccountSelection -> AccountSelectionStep(
                            state = current,
                            onAccountSelected = onAccountSelected,
                            onContinueClick = onContinueClick,
                            onRetryClick = onRetryClick,
                            onUseAnotherGoogleAccountClick = onUseAnotherGoogleAccountClick,
                            onGalleryClick = onGalleryClick,
                        )
                    }
                    Column {
                        if (isSignIn) AuthLegalLinks()
                        AuthDisclaimer()
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthLegalLinks(modifier: Modifier = Modifier) = ExternalLinks { open ->
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        TextButton(onClick = { open(R.string.privacy_policy_url) }) {
            Text(text = stringResource(R.string.settings_privacy))
        }
        TextButton(onClick = { open(R.string.terms_of_use_url) }) {
            Text(text = stringResource(R.string.settings_terms))
        }
    }
}

@PreviewUI
@Composable
private fun AuthPanePreview(
    @PreviewParameter(provider = AuthPanePreviewProvider::class) state: AuthUiState,
) {
    PreviewContainer {
        AuthPaneImpl(
            state = state,
            onSignInClick = {},
            onAccountSelected = {},
            onContinueClick = {},
            onRetryClick = {},
            onUseAnotherGoogleAccountClick = {},
            onGalleryClick = {},
            onBrowseGuides = {},
        )
    }
}

private class AuthPanePreviewProvider : PreviewParameterProvider<AuthUiState> {
    private val signedInUser = SignedInUser(
        id = "developer@example.com",
        displayName = "Developer",
    )
    private val usdAccount = AdMobAccount(
        name = "accounts/pub-1234567890123456",
        publisherId = "pub-1234567890123456",
        reportingTimeZone = "Europe/Prague",
        currencyCode = "USD",
    )
    private val eurAccount = AdMobAccount(
        name = "accounts/pub-6543210987654321",
        publisherId = "pub-6543210987654321",
        reportingTimeZone = "Europe/Berlin",
        currencyCode = "EUR",
    )

    override val values: Sequence<AuthUiState> = sequenceOf(
        AuthUiState(isRestoring = false),
        AuthUiState(
            isRestoring = false,
            step = AuthStep.AccountSelection,
            operation = AuthOperation.LoadingAccounts,
            signedInUser = signedInUser,
        ),
        AuthUiState(
            isRestoring = false,
            step = AuthStep.AccountSelection,
            signedInUser = signedInUser,
            accounts = listOf(usdAccount),
            selectedAccountName = usdAccount.name,
        ),
        AuthUiState(
            isRestoring = false,
            step = AuthStep.AccountSelection,
            signedInUser = signedInUser,
            accounts = listOf(usdAccount, eurAccount),
        ),
        AuthUiState(
            isRestoring = false,
            step = AuthStep.AccountSelection,
            signedInUser = signedInUser,
            message = UiMessage(UiMessageKind.NoAdMobAccounts),
        ),
        AuthUiState(
            isRestoring = false,
            step = AuthStep.AccountSelection,
            signedInUser = signedInUser,
            message = UiMessage(UiMessageKind.LoadAccountsFailed),
        ),
    )
}
