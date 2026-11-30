package com.tangem.features.collectibles.impl.activitylog.details.ui.state

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.extensions.TextReference
import kotlinx.collections.immutable.ImmutableList

/**
 * @param headline the signed USD amount, or the card's name for a received NFT
 * @param description the signed USDC amount; `null` for a received NFT
 */
@Immutable
internal data class CollectiblesActivityDetailsUM(
    val title: TextReference,
    val dateTime: TextReference,
    val icon: ImageVector,
    val headline: TextReference,
    val description: TextReference?,
    val status: StatusUM,
    val rows: ImmutableList<RowUM>,
    val isBalanceHidden: Boolean,
    val onGetAssistanceClick: () -> Unit,
) : TangemBottomSheetConfigContent {

    enum class StatusUM { Completed, Refunded }

    /** @property onExploreClick opens the transaction in the explorer: the title does, the value and the copy icon copy */
    data class RowUM(
        val title: TextReference,
        val value: TextReference,
        val onCopyClick: (() -> Unit)? = null,
        val onExploreClick: (() -> Unit)? = null,
    )
}