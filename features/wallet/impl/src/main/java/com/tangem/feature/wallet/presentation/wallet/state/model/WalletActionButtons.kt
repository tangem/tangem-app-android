package com.tangem.feature.wallet.presentation.wallet.state.model

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.R as CoreUiR

/**
 * Model for action buttons on the wallet card. It contains the button's text, icon, click listener, and enabled state.
 */
@Immutable
internal sealed class WalletActionButtons(
    private val text: TextReference,
    @DrawableRes private val iconRes: Int,
) {

    abstract val onClick: () -> Unit

    abstract val isEnabled: Boolean

    val buttonUM: TangemButtonUM
        get() = TangemButtonUM(
            text = text,
            iconStart = TangemIconUM.Icon(iconRes = iconRes),
            variant = TangemButton.Variant.Material,
            size = TangemButton.Size.X14,
            onClick = onClick,
            isEnabled = isEnabled,
        )

    data class Buy(
        override val onClick: () -> Unit,
        override val isEnabled: Boolean,
    ) : WalletActionButtons(
        text = resourceReference(R.string.common_buy),
        iconRes = CoreUiR.drawable.ic_plus_default_24,
    )

    data class AddFunds(
        override val onClick: () -> Unit,
        override val isEnabled: Boolean,
    ) : WalletActionButtons(
        text = resourceReference(R.string.actionbutton_addfunds_title),
        iconRes = CoreUiR.drawable.ic_arrow_down_24,
    )

    data class Swap(
        override val onClick: () -> Unit,
        override val isEnabled: Boolean,
    ) : WalletActionButtons(
        text = resourceReference(R.string.actionbutton_swap_title),
        iconRes = CoreUiR.drawable.ic_exchange_default_24,
    )

    data class Sell(
        override val onClick: () -> Unit,
        override val isEnabled: Boolean,
    ) : WalletActionButtons(
        text = resourceReference(R.string.common_sell),
        iconRes = CoreUiR.drawable.ic_dollar_default_24,
    )

    data class Transfer(
        override val onClick: () -> Unit,
        override val isEnabled: Boolean,
    ) : WalletActionButtons(
        text = resourceReference(R.string.actionbutton_transfer_title),
        iconRes = CoreUiR.drawable.ic_arrow_up_24,
    )
}