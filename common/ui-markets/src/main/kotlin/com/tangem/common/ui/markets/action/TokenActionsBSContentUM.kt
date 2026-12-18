package com.tangem.common.ui.markets.action

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import kotlinx.collections.immutable.ImmutableList
import com.tangem.core.ui.R as CoreUiR

data class TokenActionsBSContentUM(
    val title: String,
    val actions: ImmutableList<Action>,
    val onActionClick: (Action) -> Unit,
) : TangemBottomSheetConfigContent {

    @Immutable
    enum class Action(
        val text: TextReference,
        @DrawableRes val iconRes: Int,
    ) {
        CopyAddress(
            text = resourceReference(R.string.common_copy_address),
            iconRes = CoreUiR.drawable.ic_copy_24,
        ),
        Send(
            text = resourceReference(R.string.common_send),
            iconRes = CoreUiR.drawable.ic_arrow_up_24,
        ),
        Receive(
            text = resourceReference(R.string.common_receive),
            iconRes = CoreUiR.drawable.ic_arrow_down_24,
        ),
        Buy(
            text = resourceReference(R.string.common_buy),
            iconRes = CoreUiR.drawable.ic_plus_24,
        ),
        Sell(
            text = resourceReference(R.string.common_sell),
            iconRes = CoreUiR.drawable.ic_currency_24,
        ),
        Exchange(
            text = resourceReference(R.string.common_exchange),
            iconRes = CoreUiR.drawable.ic_exchange_horizontal_24,
        ),
        SendWithSwap(
            text = resourceReference(R.string.send_with_swap_confirm_title),
            iconRes = CoreUiR.drawable.ic_exchange_horizontal_24,
        ),
        Stake(
            text = resourceReference(R.string.common_stake),
            iconRes = CoreUiR.drawable.ic_staking_24,
        ),
        YieldMode(
            text = resourceReference(R.string.common_yield_mode),
            iconRes = CoreUiR.drawable.ic_analytics_up_mini_24,
        ),
        ;

        val order: Int = ordinal
    }
}