package mir.oslav.adrevenue.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PersonAddAlt
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.openExternalLink

@Composable
internal fun OtherSettings(modifier: Modifier = Modifier, includeConsole: Boolean = false) {
    val context = LocalContext.current
    val handler = LocalUriHandler.current
    val resources = LocalResources.current
    var choosingProfile by rememberSaveable { mutableStateOf(false) }
    var emailUnavailable by rememberSaveable { mutableStateOf(false) }
    var unavailableUrl by rememberSaveable { mutableStateOf<String?>(null) }

    fun open(@StringRes destination: Int) {
        choosingProfile = false
        val url = resources.getString(destination)
        if (!handler.openExternalLink(url)) unavailableUrl = url
    }

    Column(modifier = modifier) {
        SectionTitle(text = stringResource(if (includeConsole) R.string.settings_links else R.string.settings_other))
        Surface(shape = MaterialTheme.shapes.large, color = settingsCardColor()) {
            Column {
                if (includeConsole) {
                    LinkRow(
                        modifier = Modifier.testTag("about-console"),
                        label = R.string.settings_open_admob_console,
                        icon = rememberVectorPainter(Icons.Outlined.Language),
                        onClick = { open(R.string.settings_admob_console_url) },
                    )
                    LinkDivider()
                }
                LinkRow(
                    modifier = Modifier.testTag("settings-feedback"),
                    label = R.string.settings_feedback,
                    icon = rememberVectorPainter(Icons.Outlined.Email),
                    actionLabel = R.string.settings_choose_email_app,
                    onClick = { emailUnavailable = !context.openFeedbackChooser() },
                )
                LinkDivider()
                LinkRow(
                    modifier = Modifier.testTag("settings-rate"),
                    label = R.string.settings_rate,
                    icon = rememberVectorPainter(Icons.Outlined.StarBorder),
                    onClick = { open(R.string.settings_rate_url) },
                )
                LinkDivider()
                LinkRow(
                    modifier = Modifier.testTag("settings-github"),
                    label = R.string.settings_github,
                    icon = painterResource(R.drawable.ic_logo_github),
                    onClick = { open(R.string.settings_github_url) },
                )
                LinkDivider()
                LinkRow(
                    modifier = Modifier.testTag("settings-social"),
                    label = R.string.settings_follow_developer,
                    icon = rememberVectorPainter(Icons.Outlined.PersonAddAlt),
                    opensPicker = true,
                    onClick = { choosingProfile = true },
                )
            }
        }
    }

    if (choosingProfile) {
        SocialPicker(onDismiss = { choosingProfile = false }, onOpen = ::open)
    }
    if (emailUnavailable) {
        UnavailableLinkDialog(
            title = R.string.settings_email_unavailable,
            details = stringResource(
                R.string.settings_feedback_details,
                stringResource(R.string.settings_feedback_email),
                stringResource(R.string.settings_feedback_subject),
            ),
            onDismiss = { emailUnavailable = false },
        )
    }
    unavailableUrl?.let { url ->
        UnavailableLinkDialog(
            title = R.string.settings_link_unavailable,
            details = url,
            onDismiss = { unavailableUrl = null },
        )
    }
}

private fun Context.openFeedbackChooser(): Boolean {
    val address = getString(R.string.settings_feedback_email)
    val subject = getString(R.string.settings_feedback_subject)
    // Some email apps read only the mailto URI, others use the intent extras.
    val draft = Intent(
        Intent.ACTION_SENDTO,
        "mailto:$address?subject=${Uri.encode(subject)}".toUri()
    ).apply {
        putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
        putExtra(Intent.EXTRA_SUBJECT, subject)
    }
    return try {
        // The system chooser itself can resolve even when there are no mail apps.
        if (draft.resolveActivity(packageManager) == null) return false
        startActivity(Intent.createChooser(draft, getString(R.string.settings_choose_email_app)))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

@Composable
private fun UnavailableLinkDialog(
    modifier: Modifier = Modifier,
    @StringRes title: Int,
    details: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(title)) },
        text = {
            SelectionContainer {
                Text(text = details, modifier = Modifier.verticalScroll(rememberScrollState()))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(android.R.string.ok)) }
        },
    )
}

@Composable
private fun SocialPicker(
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
    onOpen: (Int) -> Unit
) {
    val facebookProfile = stringResource(
        R.string.settings_facebook_profile,
        stringResource(R.string.settings_facebook_name)
    )
    val xProfile =
        stringResource(R.string.settings_x_profile, stringResource(R.string.settings_x_handle))
    val darkBackground = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.settings_follow_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                LinkRow(
                    modifier = Modifier
                        .testTag("settings-facebook")
                        .semantics { contentDescription = facebookProfile },
                    label = R.string.settings_facebook_name,
                    icon = painterResource(R.drawable.ic_logo_facebook),
                    iconTint = Color.Unspecified,
                    horizontalPadding = 0.dp,
                    onClick = { onOpen(R.string.settings_facebook_url) },
                )
                HorizontalDivider()
                LinkRow(
                    modifier = Modifier
                        .testTag("settings-x")
                        .semantics { contentDescription = xProfile },
                    label = R.string.settings_x_handle,
                    icon = painterResource(R.drawable.ic_logo_x),
                    iconTint = if (darkBackground) Color.White else Color.Black,
                    horizontalPadding = 0.dp,
                    onClick = { onOpen(R.string.settings_x_url) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.account_cancel)) }
        },
    )
}

@Composable
internal fun LegalSettings(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(text = stringResource(R.string.settings_legal))
            Text(
                text = stringResource(R.string.settings_coming_soon),
                modifier = Modifier.padding(end = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(shape = MaterialTheme.shapes.large, color = settingsCardColor()) {
            Column {
                // TODO: Enable each link when its document is published.
                LinkRow(
                    modifier = Modifier.testTag("settings-privacy"),
                    label = R.string.settings_privacy,
                    icon = rememberVectorPainter(Icons.Outlined.PrivacyTip),
                )
                LinkDivider()
                LinkRow(
                    modifier = Modifier.testTag("settings-terms"),
                    label = R.string.settings_terms,
                    icon = rememberVectorPainter(Icons.Outlined.Description),
                )
            }
        }
    }
}

@Composable
private fun LinkDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier = modifier.padding(start = 56.dp, end = 16.dp))
}

@Composable
private fun LinkRow(
    modifier: Modifier = Modifier,
    @StringRes label: Int,
    icon: Painter,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    horizontalPadding: Dp = 16.dp,
    opensPicker: Boolean = false,
    @StringRes actionLabel: Int = if (opensPicker) R.string.settings_choose_platform else R.string.settings_open_link,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val action = if (onClick == null) {
        val status = stringResource(R.string.settings_coming_soon)
        Modifier.semantics(mergeDescendants = true) {
            disabled()
            stateDescription = status
        }
    } else {
        Modifier.clickable(
            role = Role.Button,
            onClickLabel = stringResource(actionLabel),
            onClick = onClick,
        )
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(action)
            .padding(horizontal = horizontalPadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = if (onClick == null) colors.onSurfaceVariant else iconTint,
        )
        Text(
            text = stringResource(label),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = if (onClick == null) colors.onSurfaceVariant else colors.onSurface,
        )
        if (onClick != null) {
            Icon(
                imageVector = if (opensPicker) Icons.Outlined.ExpandMore else Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun OtherSettingsPreview() {
    PreviewContainer {
        OtherSettings(modifier = Modifier.padding(16.dp))
    }
}

@PreviewLightDark
@Composable
private fun OtherSettingsWithConsolePreview() {
    PreviewContainer {
        OtherSettings(modifier = Modifier.padding(16.dp), includeConsole = true)
    }
}

@PreviewLightDark
@Composable
private fun LegalSettingsPreview() {
    PreviewContainer {
        LegalSettings(modifier = Modifier.padding(16.dp))
    }
}

@PreviewLightDark
@Composable
private fun SocialPickerPreview() {
    PreviewContainer {
        SocialPicker(onDismiss = {}, onOpen = {})
    }
}

@PreviewLightDark
@Composable
private fun UnavailableLinkDialogPreview() {
    PreviewContainer {
        UnavailableLinkDialog(
            title = R.string.settings_link_unavailable,
            details = stringResource(R.string.settings_github_url),
            onDismiss = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun UnavailableEmailDialogPreview() {
    PreviewContainer {
        UnavailableLinkDialog(
            title = R.string.settings_email_unavailable,
            details = stringResource(
                R.string.settings_feedback_details,
                stringResource(R.string.settings_feedback_email),
                stringResource(R.string.settings_feedback_subject),
            ),
            onDismiss = {},
        )
    }
}
