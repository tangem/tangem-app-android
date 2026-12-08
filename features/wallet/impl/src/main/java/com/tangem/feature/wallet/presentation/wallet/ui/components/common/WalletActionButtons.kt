package com.tangem.feature.wallet.presentation.wallet.ui.components.common

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletManageButton
import com.tangem.feature.wallet.presentation.wallet.ui.components.multicurrency.MultiCurrencyAction
import kotlinx.collections.immutable.ImmutableList

private const val ACTIONS_CONTENT_TYPE = "Actions"

/**
 * Action buttons. Like, "Buy", "Sell", etc
 *
 * @param actions             list of buttons
 * @param selectedWalletIndex selected wallet index for creating a unique key
 * @param modifier            modifier
 *
[REDACTED_AUTHOR]
 */
internal fun LazyListScope.actions(
    actions: ImmutableList<WalletManageButton>,
    selectedWalletIndex: Int,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return

    item(key = ACTIONS_CONTENT_TYPE + selectedWalletIndex, contentType = ACTIONS_CONTENT_TYPE) {
        Row(
            modifier = modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .animateItem(fadeInSpec = null, fadeOutSpec = null),
            horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.fastForEach { action ->
                key(action::class.java) {
                    MultiCurrencyAction(
                        config = action.config,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}