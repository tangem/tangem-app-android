package com.tangem.feature.wallet.presentation.wallet.state.model

import androidx.compose.runtime.Immutable
import com.tangem.core.res.R
import com.tangem.core.ui.components.buttons.actions.ActionButtonConfig
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.R as CoreUiR

/**
 * Wallet manage button state
 *
 * @property config action config
 *
[REDACTED_AUTHOR]
 */
@Immutable
internal sealed class WalletManageButton(val config: ActionButtonConfig) {

    /** Is click enabled */
    abstract val isEnabled: Boolean

    /** Whether to dim content */
    abstract val shouldDimContent: Boolean

    /** Lambda be invoked when manage button is clicked */
    abstract val onClick: () -> Unit

    /** Lambda be invoked when manage button is long clicked */
    open val onLongClick: (() -> TextReference?)? = null

    /**
     * Buy
     *
     * @property enabled button click availability
     * @property dimContent determines whether the button content will be dimmed
     * @property onClick lambda be invoked when Buy button is clicked
     */
    data class Buy(
        override val isEnabled: Boolean,
        override val shouldDimContent: Boolean,
        override val onClick: () -> Unit,
        val isInProgress: Boolean = false,
    ) :
        WalletManageButton(
            config = ActionButtonConfig(
                text = TextReference.Res(id = R.string.common_buy),
                iconResId = CoreUiR.drawable.ic_plus_24,
                onClick = onClick,
                isEnabled = isEnabled,
                shouldDimContent = shouldDimContent,
                isInProgress = isInProgress,
            ),
        )

    data class AddFunds(
        override val isEnabled: Boolean,
        override val shouldDimContent: Boolean,
        override val onClick: () -> Unit,
    ) : WalletManageButton(
        config = ActionButtonConfig(
            text = TextReference.Res(id = R.string.common_add_funds),
            iconResId = CoreUiR.drawable.ic_arrow_down_24,
            onClick = onClick,
            isEnabled = isEnabled,
            shouldDimContent = shouldDimContent,
        ),
    )

    /**
     * Send
     *
     * @property enabled button click availability
     * @property dimContent determines whether the button content will be dimmed
     * @property onClick lambda be invoked when Send button is clicked
     */
    data class Send(
        override val isEnabled: Boolean,
        override val shouldDimContent: Boolean,
        override val onClick: () -> Unit,
    ) : WalletManageButton(
        config = ActionButtonConfig(
            text = TextReference.Res(id = R.string.common_send),
            iconResId = CoreUiR.drawable.ic_arrow_up_24,
            onClick = onClick,
            isEnabled = isEnabled,
            shouldDimContent = shouldDimContent,
        ),
    )

    /**
     * Receive
     *
     * @property onClick lambda be invoked when Receive button is clicked
     * @property onLongClick lambda be invoked when Receive button is long clicked
     */
    data class Receive(
        override val isEnabled: Boolean,
        override val shouldDimContent: Boolean,
        override val onClick: () -> Unit,
        override val onLongClick: (() -> TextReference?)?,
    ) : WalletManageButton(
        config = ActionButtonConfig(
            text = TextReference.Res(id = R.string.common_receive),
            iconResId = CoreUiR.drawable.ic_arrow_down_24,
            isEnabled = isEnabled,
            shouldDimContent = shouldDimContent,
            onClick = onClick,
            onLongClick = onLongClick,
        ),
    )

    data class Stake(
        override val isEnabled: Boolean,
        override val shouldDimContent: Boolean,
        override val onClick: () -> Unit,
    ) : WalletManageButton(
        config = ActionButtonConfig(
            text = TextReference.Res(id = R.string.common_stake),
            iconResId = CoreUiR.drawable.ic_staking_24,
            onClick = onClick,
            isEnabled = isEnabled,
            shouldDimContent = shouldDimContent,
        ),
    )

    /**
     * Sell
     *
     * @property enabled button click availability
     * @property dimContent determines whether the button content will be dimmed
     * @property onClick lambda be invoked when Sell button is clicked
     */
    data class Sell(
        override val isEnabled: Boolean,
        override val shouldDimContent: Boolean,
        override val onClick: () -> Unit,
        val isInProgress: Boolean = false,
    ) : WalletManageButton(
        config = ActionButtonConfig(
            text = TextReference.Res(id = R.string.common_sell),
            iconResId = CoreUiR.drawable.ic_currency_24,
            onClick = onClick,
            isEnabled = isEnabled,
            shouldDimContent = shouldDimContent,
            isInProgress = isInProgress,
        ),
    )

    /**
     * Transfer
     *
     * @property enabled button click availability
     * @property dimContent determines whether the button content will be dimmed
     * @property onClick lambda be invoked when Transfer button is clicked
     */
    data class Transfer(
        override val isEnabled: Boolean,
        override val shouldDimContent: Boolean,
        override val onClick: () -> Unit,
        val isInProgress: Boolean = false,
    ) : WalletManageButton(
        config = ActionButtonConfig(
            text = TextReference.Res(id = R.string.common_transfer),
            iconResId = CoreUiR.drawable.ic_arrow_up_24,
            onClick = onClick,
            isEnabled = isEnabled,
            shouldDimContent = shouldDimContent,
            isInProgress = isInProgress,
        ),
    )

    /**
     * Swap
     *
     * @property enabled button click availability
     * @property dimContent determines whether the button content will be dimmed
     * @property onClick lambda be invoked when Swap button is clicked
     */
    data class Swap(
        override val isEnabled: Boolean,
        override val shouldDimContent: Boolean,
        override val onClick: () -> Unit,
        val isInProgress: Boolean = false,
        val shouldShowBadge: Boolean = false,
    ) : WalletManageButton(
        config = ActionButtonConfig(
            text = TextReference.Res(id = R.string.swapping_swap_action),
            iconResId = CoreUiR.drawable.ic_exchange_vertical_24,
            onClick = onClick,
            isEnabled = isEnabled,
            shouldDimContent = shouldDimContent,
            isInProgress = isInProgress,
            shouldShowBadge = shouldShowBadge,
        ),
    )
}