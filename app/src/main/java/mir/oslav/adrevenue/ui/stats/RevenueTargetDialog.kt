package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget

@Composable
internal fun RevenueTargetDialog(
    target: CachedRevenueTarget?,
    currencyCode: String,
    onSave: (amountMicros: Long, rangeDays: Int) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var amountInput by rememberSaveable(target?.amountMicros) {
        mutableStateOf(revenueTargetAmountInput(amountMicros = target?.amountMicros))
    }
    var daysInput by rememberSaveable(target?.rangeDays) {
        mutableStateOf(
            (target?.rangeDays ?: DEFAULT_REVENUE_TARGET_RANGE_DAYS).toString(),
        )
    }
    val amountMicros = remember(amountInput) {
        parseRevenueTargetAmountMicros(input = amountInput)
    }
    val rangeDays = remember(daysInput) {
        daysInput.toIntOrNull()?.takeIf { it in MIN_REVENUE_TARGET_RANGE_DAYS..MAX_REVENUE_TARGET_RANGE_DAYS }
    }
    val amountFocus = remember { FocusRequester() }
    val daysFocus = remember { FocusRequester() }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val amountHasError = amountMicros == null && (submitted || amountInput.isNotBlank())
    val daysHaveError = rangeDays == null && (submitted || daysInput.isNotBlank())

    fun save() {
        submitted = true
        when {
            amountMicros == null -> amountFocus.requestFocus()
            rangeDays == null -> daysFocus.requestFocus()
            else -> onSave(amountMicros, rangeDays)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Safe drawing includes the IME. Only the form scrolls when the keyboard reduces the
        // available height, so the actions stay reachable even with enlarged text.
        Surface(
            modifier = Modifier.safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp)
                .widthIn(max = 480.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.statistics_target_dialog_title),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        modifier = Modifier.fillMaxWidth().focusRequester(amountFocus).testTag("target-amount"),
                        label = {
                            Text(
                                text = if (currencyCode.isBlank()) {
                                    stringResource(R.string.statistics_target_amount)
                                } else {
                                    stringResource(R.string.statistics_target_amount_with_currency, currencyCode)
                                },
                            )
                        },
                        supportingText = if (amountHasError) {
                            { Text(text = stringResource(R.string.statistics_target_amount_error)) }
                        } else null,
                        isError = amountHasError,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(onNext = { daysFocus.requestFocus() }),
                    )
                    OutlinedTextField(
                        value = daysInput,
                        onValueChange = { daysInput = it },
                        modifier = Modifier.fillMaxWidth().focusRequester(daysFocus).testTag("target-days"),
                        label = { Text(text = stringResource(R.string.statistics_target_range_days)) },
                        supportingText = if (daysHaveError) {
                            {
                                Text(
                                    text = stringResource(
                                        R.string.statistics_target_range_error,
                                        MIN_REVENUE_TARGET_RANGE_DAYS,
                                        MAX_REVENUE_TARGET_RANGE_DAYS,
                                    ),
                                )
                            }
                        } else null,
                        isError = daysHaveError,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { save() }),
                    )
                    Text(
                        text = stringResource(R.string.statistics_target_dialog_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (target != null) {
                        TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onClear) {
                            Text(text = stringResource(R.string.statistics_target_remove))
                        }
                    }
                    TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onDismiss) {
                        Text(text = stringResource(R.string.statistics_target_cancel))
                    }
                    Button(
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = ::save,
                        enabled = amountMicros != null && rangeDays != null,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(text = stringResource(R.string.statistics_target_save))
                    }
                }
            }
        }
    }
}

private fun parseRevenueTargetAmountMicros(input: String): Long? {
    val decimal = input.trim().replace(',', '.').replace(DecimalFormatSymbols.getInstance().decimalSeparator, '.')
    if (decimal.any { it != '.' && !it.isDigit() }) return null
    val amount = decimal.toBigDecimalOrNull() ?: return null
    if (amount <= BigDecimal.ZERO) return null

    return runCatching {
        amount
            .multiply(BigDecimal.valueOf(MICROS_PER_CURRENCY_UNIT.toLong()))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
            .takeIf { micros -> micros > 0L }
    }.getOrNull()
}

private fun revenueTargetAmountInput(amountMicros: Long?): String = amountMicros
    ?.let { micros -> BigDecimal.valueOf(micros, REVENUE_TARGET_MICRO_SCALE) }
    ?.stripTrailingZeros()
    ?.toPlainString()
    ?.replace('.', DecimalFormatSymbols.getInstance().decimalSeparator)
    .orEmpty()

private const val REVENUE_TARGET_MICRO_SCALE = 6
