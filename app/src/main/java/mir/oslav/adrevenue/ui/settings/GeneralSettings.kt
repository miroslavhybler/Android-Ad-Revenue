package mir.oslav.adrevenue.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ads.LocalAdPrivacy
import mir.oslav.adrevenue.data.settings.AppMode
import mir.oslav.adrevenue.data.settings.AppSettings

@Composable
internal fun GeneralSettings(
    modifier: Modifier = Modifier,
    settings: AppSettings,
    onAppMode: (AppMode) -> Unit,
    onDynamicColors: (Boolean) -> Unit,
    onLocalCache: (Boolean) -> Unit,
) {
    var confirmingRemoval by rememberSaveable { mutableStateOf(false) }
    if (confirmingRemoval) {
        SettingsConfirmation(
            title = stringResource(R.string.settings_cache_off_title),
            message = stringResource(R.string.settings_cache_off_message),
            action = stringResource(R.string.settings_turn_off),
            actionTag = "settings-confirm-cache-off",
            cancelTag = "settings-cancel-cache-off",
            onDismiss = { confirmingRemoval = false },
            onConfirm = { onLocalCache(false) },
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = settingsCardColor(),
    ) {
        Column {
            AppModePicker(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                selected = settings.appMode,
                onSelect = onAppMode,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SettingSwitch(
                    modifier = Modifier.testTag("settings-dynamic-colors"),
                    title = stringResource(R.string.settings_dynamic_colors),
                    summary = stringResource(R.string.settings_dynamic_colors_hint),
                    checked = settings.dynamicColors,
                    onCheckedChange = onDynamicColors,
                )
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SettingSwitch(
                modifier = Modifier.testTag("settings-local-cache"),
                title = stringResource(R.string.settings_local_cache),
                summary = stringResource(
                    if (settings.localCache) R.string.settings_cache_enabled else R.string.settings_cache_disabled,
                ),
                checked = settings.localCache,
                onCheckedChange = { enabled ->
                    if (enabled) onLocalCache(true) else confirmingRemoval = true
                },
            )
            val privacy = LocalAdPrivacy.current
            privacy.openOptions?.let { openOptions ->
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().testTag("settings-ad-privacy")
                        .clickable(enabled = !privacy.busy, role = Role.Button, onClick = openOptions)
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_ad_privacy),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
                }
            }
        }
    }
}

@Composable
private fun AppModePicker(modifier: Modifier = Modifier, selected: AppMode, onSelect: (AppMode) -> Unit) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(R.string.settings_app_mode), style = MaterialTheme.typography.titleMedium)
        BoxWithConstraints {
            val modes = AppMode.entries
            if (maxWidth >= 264.dp * LocalDensity.current.fontScale) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, mode ->
                        SegmentedButton(
                            modifier = Modifier.testTag("mode-$mode").heightIn(min = 48.dp),
                            selected = selected == mode,
                            onClick = { onSelect(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                        ) {
                            Text(text = mode.label())
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.selectableGroup()) {
                    modes.forEach { mode ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("mode-$mode")
                                .selectable(
                                    selected = selected == mode,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(mode) },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = selected == mode, onClick = null)
                            Text(text = mode.label())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppMode.label() = stringResource(
    when (this) {
        AppMode.System -> R.string.settings_mode_system
        AppMode.Light -> R.string.settings_mode_light
        AppMode.Dark -> R.string.settings_mode_dark
    },
)

@Composable
private fun SettingSwitch(
    modifier: Modifier = Modifier,
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(text = summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
