package mir.oslav.adrevenue.ui

import android.content.ActivityNotFoundException
import androidx.annotation.StringRes
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import mir.oslav.adrevenue.R

internal fun UriHandler.openExternalLink(url: String): Boolean = try {
    openUri(uri = url)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: IllegalArgumentException) {
    false
} catch (_: SecurityException) {
    false
}

/** Leave a selectable address when no app can open the link. */
@Composable
internal fun ExternalLinks(content: @Composable (open: (Int) -> Unit) -> Unit) {
    val handler = LocalUriHandler.current
    val resources = LocalResources.current
    var unavailableUrl by rememberSaveable { mutableStateOf<String?>(null) }

    fun open(@StringRes destination: Int) {
        val url = resources.getString(destination)
        if (!handler.openExternalLink(url = url)) unavailableUrl = url
    }

    content(::open)
    unavailableUrl?.let { url ->
        UnavailableLinkDialog(
            title = R.string.settings_link_unavailable,
            details = url,
            onDismiss = { unavailableUrl = null },
        )
    }
}

@Composable
internal fun UnavailableLinkDialog(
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
