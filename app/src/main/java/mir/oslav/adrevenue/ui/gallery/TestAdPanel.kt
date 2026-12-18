package mir.oslav.adrevenue.ui.gallery

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import kotlinx.coroutines.delay
import mir.oslav.adrevenue.R

internal sealed interface PreviewStatus {
    data object Idle : PreviewStatus
    data object Loading : PreviewStatus
    data object Rendered : PreviewStatus
    data class Ready(val show: () -> Unit) : PreviewStatus
    data object Showing : PreviewStatus
    data object Dismissed : PreviewStatus
    data object Skipped : PreviewStatus
    data object Offline : PreviewStatus
    data object InitFailed : PreviewStatus
    data object TimedOut : PreviewStatus
    data object ShowFailed : PreviewStatus
    data class LoadFailed(val error: LoadAdError? = null) : PreviewStatus
}

private const val LOAD_TIMEOUT_MS = 20_000L

/** Only an explicit tap starts a request. Leaving this placement releases even a ready full-screen ad. */
@Composable
internal fun TestAdPanel(
    modifier: Modifier = Modifier,
    variant: GalleryVariant,
    widthDp: Int,
    prepare: suspend () -> SdkAvailability,
) {
    var request by remember { mutableIntStateOf(value = 0) }
    var status by remember { mutableStateOf<PreviewStatus>(value = PreviewStatus.Idle) }
    var earned by remember { mutableStateOf(value = false) }
    var offer by remember { mutableStateOf(value = false) }
    val rewarded = variant == GalleryVariant.Rewarded || variant == GalleryVariant.RewardedInterstitial
    val inset = Modifier.padding(horizontal = 16.dp)
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 8.dp),
    ) {
        val current = status
        when (current) {
            PreviewStatus.Loading, PreviewStatus.Rendered, is PreviewStatus.Ready, PreviewStatus.Showing -> {
                key(request) {
                    var initialized by remember { mutableStateOf(value = false) }
                    LaunchedEffect(key1 = Unit) {
                        when (prepare()) {
                            SdkAvailability.Ready -> initialized = true
                            SdkAvailability.Offline -> status = PreviewStatus.Offline
                            SdkAvailability.Failed -> status = PreviewStatus.InitFailed
                        }
                    }
                    // Use the same slot for progress and the preview so loading doesn't push the code down.
                    Box(contentAlignment = Alignment.Center) {
                        if (current == PreviewStatus.Loading) {
                            LaunchedEffect(key1 = Unit) {
                                delay(timeMillis = LOAD_TIMEOUT_MS)
                                if (status == PreviewStatus.Loading) status = PreviewStatus.TimedOut
                            }
                            Row(
                                modifier = inset.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(size = 24.dp))
                                StatusText(message = R.string.gallery_loading)
                            }
                        }
                        if (initialized) {
                            if (variant.format.usesGoogleSdkDirectly) {
                                SdkFullScreen(variant = variant, onStatus = { status = it }, onReward = { earned = true })
                            } else {
                                JetTestAd(
                                    variant = variant, widthDp = widthDp,
                                    onStatus = { status = it }, onReward = { earned = true },
                                )
                            }
                        }
                    }
                    if (current is PreviewStatus.Ready) {
                        Button(
                            modifier = inset.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                            onClick = { if (rewarded) offer = true else current.show() },
                        ) {
                            Text(text = stringResource(id = R.string.gallery_show))
                        }
                        if (offer) {
                            RewardOffer(
                                onWatch = {
                                    offer = false
                                    current.show()
                                },
                                onSkip = {
                                    offer = false
                                    status = PreviewStatus.Skipped
                                },
                            )
                        }
                    }
                }
            }
            else -> {
                current.message(earned = earned, rewarded = rewarded)?.let { StatusText(message = it) }
                val action = when (current) {
                    PreviewStatus.Idle -> R.string.gallery_load
                    PreviewStatus.Dismissed, PreviewStatus.Skipped -> R.string.gallery_again
                    else -> R.string.gallery_retry
                }
                Button(
                    modifier = inset.fillMaxWidth(),
                    onClick = {
                        request++
                        earned = false
                        status = PreviewStatus.Loading
                    },
                ) {
                    Text(text = stringResource(id = action))
                }
            }
        }
    }
}

@Composable
private fun StatusText(modifier: Modifier = Modifier, @StringRes message: Int) {
    Text(
        modifier = modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        text = stringResource(id = message),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun RewardOffer(onWatch: () -> Unit, onSkip: () -> Unit) {
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text(text = stringResource(id = R.string.gallery_offer)) },
        text = { Text(text = stringResource(id = R.string.gallery_terms)) },
        confirmButton = {
            TextButton(onClick = onWatch) { Text(text = stringResource(id = R.string.gallery_watch)) }
        },
        dismissButton = {
            TextButton(onClick = onSkip) { Text(text = stringResource(id = R.string.gallery_skip)) }
        },
    )
}

@StringRes
private fun PreviewStatus.message(earned: Boolean, rewarded: Boolean): Int? = when (this) {
    PreviewStatus.Offline -> R.string.gallery_offline
    PreviewStatus.InitFailed -> R.string.gallery_init_failed
    PreviewStatus.TimedOut -> R.string.gallery_timed_out
    PreviewStatus.ShowFailed -> R.string.gallery_show_failed
    PreviewStatus.Skipped -> R.string.gallery_skipped
    PreviewStatus.Dismissed -> when {
        earned -> R.string.gallery_earned
        rewarded -> R.string.gallery_no_reward
        else -> R.string.gallery_closed
    }
    is PreviewStatus.LoadFailed -> when (error?.code) {
        LoadAdError.ErrorCode.NETWORK_ERROR -> R.string.gallery_network
        LoadAdError.ErrorCode.TIMEOUT -> R.string.gallery_timed_out
        LoadAdError.ErrorCode.NO_FILL -> R.string.gallery_no_inventory
        else -> R.string.gallery_load_failed
    }
    else -> null
}
