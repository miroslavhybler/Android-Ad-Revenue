package mir.oslav.adrevenue.ui.gallery

import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import mir.oslav.adrevenue.R

private enum class Step {
    Poster, Intro, Offer, Playing, Finished, Skipped, Closed, Stopped;

    val running: Boolean get() = this == Intro || this == Playing
}

private val GalleryVariant.rewarded: Boolean
    get() = this == GalleryVariant.Rewarded || this == GalleryVariant.RewardedInterstitial

private val GalleryVariant.firstStep: Step
    get() = when (this) {
        GalleryVariant.AppOpen, GalleryVariant.Interstitial, GalleryVariant.RewardedInterstitial -> Step.Intro
        GalleryVariant.Rewarded -> Step.Offer
        else -> Step.Playing
    }

/** A self-contained, fictional app. Playback and any sample reward exist only in this preview. */
@Composable
internal fun GalleryPlayer(
    modifier: Modifier = Modifier,
    variant: GalleryVariant,
    display: PreviewDisplay,
    maxStageHeight: Dp,
    stageWidth: Dp,
    controlsWidth: Dp,
) {
    var step by remember(variant) { mutableStateOf(value = Step.Poster) }
    val progress = remember(variant, step) { Animatable(initialValue = 0f) }
    val owner = LocalLifecycleOwner.current
    val current = step
    if (current.running) {
        LaunchedEffect(variant, current, owner) {
            owner.repeatOnLifecycle(state = Lifecycle.State.RESUMED) {
                val duration = if (current == Step.Intro) 1_500 else 4_500
                val remaining = (duration * (1f - progress.value)).toInt()
                if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
                    // Show each scene without animating it, including time to decline a reward.
                    delay(timeMillis = remaining.toLong())
                } else {
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = remaining, easing = LinearEasing),
                    )
                }
                // A close/skip at the end of the animation must win over the completion callback.
                if (step == current) {
                    step = when {
                        current == Step.Playing -> Step.Finished
                        variant.rewarded -> Step.Offer
                        else -> Step.Playing
                    }
                }
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        val inset = 10.dp
        val fittedHeight = (stageWidth - inset * 2) * (display.outerHeight / display.outerWidth) + inset * 2
        val stageHeight = minOf(maxStageHeight, fittedHeight)
        val status = stringResource(id = variant.status(current))
        val stage: @Composable (Modifier) -> Unit = { bounds ->
            val description = stringResource(R.string.gallery_sample_description, stringResource(variant.title), status)
            Box(
                modifier = bounds.height(stageHeight).clipToBounds()
                    .clearAndSetSemantics {
                        role = Role.Image
                        contentDescription = description
                    },
            ) {
                GalleryDevice(
                    modifier = Modifier.matchParentSize().padding(all = inset),
                    display = display,
                ) {
                    Crossfade(
                        targetState = current, animationSpec = tween(durationMillis = 180),
                        label = "Ad simulation",
                    ) { frame ->
                        PreviewScene(variant = variant, step = frame, progress = progress.value)
                    }
                }
                if (current.running) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().align(alignment = Alignment.BottomCenter),
                        progress = { progress.value },
                    )
                }
            }
        }
        val controls: @Composable (Modifier) -> Unit = { bounds ->
            PlayerControls(
                modifier = bounds, variant = variant, step = current, status = status, onChange = { step = it },
            )
        }
        if (controlsWidth > 0.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                stage(Modifier.weight(weight = 1f))
                controls(Modifier.width(width = controlsWidth).heightIn(min = stageHeight))
            }
        } else {
            Column {
                stage(Modifier.fillMaxWidth())
                controls(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PreviewScene(variant: GalleryVariant, step: Step, progress: Float) {
    when (step) {
        Step.Poster, Step.Stopped -> TrailPoster(variant = variant)
        Step.Intro -> TrailIntro(appOpen = variant == GalleryVariant.AppOpen)
        Step.Offer -> TrailOffer(interstitial = variant == GalleryVariant.RewardedInterstitial)
        Step.Playing -> when (variant.format) {
            GalleryFormat.Banner, GalleryFormat.Native ->
                PlacementPreview(variant = variant, playing = true, progress = progress)
            GalleryFormat.AppOpen -> Column {
                Text(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    text = stringResource(id = R.string.gallery_continue),
                    style = MaterialTheme.typography.titleMedium,
                )
                GalleryFullscreenAd(progress = progress)
            }
            else -> GalleryFullscreenAd(progress = progress)
        }
        Step.Finished, Step.Closed, Step.Skipped -> when (variant) {
            GalleryVariant.Interstitial, GalleryVariant.RewardedInterstitial ->
                TripSummary(guide = variant.rewarded && step == Step.Finished)
            GalleryVariant.AppOpen, GalleryVariant.NativeFullScreen -> TrailFeed()
            GalleryVariant.Rewarded -> if (step == Step.Finished) GuideUnlocked() else TrailFeed()
            else -> PlacementPreview(variant = variant)
        }
    }
}

@Composable
private fun PlayerControls(
    modifier: Modifier = Modifier,
    variant: GalleryVariant,
    step: Step,
    status: String,
    onChange: (Step) -> Unit,
) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            if (step == Step.Offer) {
                Text(
                    modifier = Modifier.padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    text = stringResource(id = R.string.gallery_terms),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (step == Step.Offer) {
                    Button(onClick = { onChange(Step.Playing) }) { Text(text = stringResource(R.string.gallery_watch)) }
                    OutlinedButton(onClick = { onChange(Step.Skipped) }) {
                        Text(text = stringResource(R.string.gallery_skip))
                    }
                } else {
                    val stop = step == Step.Intro || variant.inFeed || variant.format == GalleryFormat.Banner
                    val label = when {
                        step == Step.Poster -> R.string.gallery_play
                        !step.running -> R.string.gallery_replay
                        stop -> R.string.gallery_stop
                        else -> R.string.gallery_close
                    }
                    val next = when {
                        !step.running -> variant.firstStep
                        stop -> Step.Stopped
                        variant.rewarded -> Step.Skipped
                        else -> Step.Closed
                    }
                    Button(onClick = { onChange(next) }) {
                        Icon(
                            modifier = Modifier.size(size = 18.dp),
                            imageVector = when {
                                step.running -> Icons.Default.Close
                                step == Step.Poster -> Icons.Default.PlayArrow
                                else -> Icons.Default.Replay
                            },
                            contentDescription = null,
                        )
                        Text(modifier = Modifier.padding(start = 6.dp), text = stringResource(id = label))
                    }
                    Text(
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        text = status,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@StringRes
private fun GalleryVariant.status(step: Step): Int = when (step) {
    Step.Poster -> when {
        this == GalleryVariant.WideSkyscraper -> R.string.gallery_tablet
        inFeed -> R.string.gallery_demo
        this == GalleryVariant.NativeFullScreen -> R.string.gallery_native_full_status
        format == GalleryFormat.Banner -> R.string.gallery_pinned
        else -> R.string.gallery_app_status
    }
    Step.Intro -> if (this == GalleryVariant.AppOpen) R.string.gallery_loading else R.string.gallery_intro_status
    Step.Offer -> R.string.gallery_choose
    Step.Playing -> when {
        rewarded -> R.string.gallery_reward_status
        this == GalleryVariant.AppOpen -> R.string.gallery_open_status
        this == GalleryVariant.NativeVideo -> R.string.gallery_video_status
        this == GalleryVariant.NativeFullScreen -> R.string.gallery_native_full_status
        inFeed -> R.string.gallery_feed_status
        format == GalleryFormat.Banner -> R.string.gallery_anchored_status
        else -> R.string.gallery_full_status
    }
    Step.Stopped -> R.string.gallery_stopped
    Step.Skipped -> R.string.gallery_skipped
    Step.Closed -> R.string.gallery_closed
    Step.Finished -> when {
        rewarded -> R.string.gallery_earned
        this == GalleryVariant.AppOpen || this == GalleryVariant.Interstitial -> R.string.gallery_returned
        else -> R.string.gallery_ended
    }
}
