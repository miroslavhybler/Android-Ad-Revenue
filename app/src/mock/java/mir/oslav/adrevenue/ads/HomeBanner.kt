package mir.oslav.adrevenue.ads

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun rememberHomeBanner(
    listState: LazyListState,
    horizontalPadding: Dp,
    interacting: Boolean,
): (@Composable () -> Unit)? = null
