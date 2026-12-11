package com.tangem.feature.tokendetails.presentation.tokendetails.state

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.res.R
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.components.marketprice.MarketPriceBlockState
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import com.tangem.core.ui.R as CoreUiR

@ModelScoped
internal class TokenDetailsStateController @Inject constructor() {

    val uiState: StateFlow<TokenDetailsUM>
        field = MutableStateFlow(value = getInitialState())

    val value: TokenDetailsUM get() = uiState.value

    val isBalanceHidden: Flow<Boolean> = uiState
        .map { it.isBalanceHidden }
        .distinctUntilChanged()

    fun update(function: (TokenDetailsUM) -> TokenDetailsUM) {
        uiState.update(function = function)
    }

    fun update(transformer: Transformer<TokenDetailsUM>) {
        uiState.update(function = transformer::transform)
    }

    private fun getInitialState(): TokenDetailsUM {
        return TokenDetailsUM(
            topAppBarUM = TokenDetailsTopAppBarUM(
                titleState = TokenDetailsTopAppBarUM.TitleState.Simple(tokenName = ""),
                subtitle = TextReference.EMPTY,
                onBackClick = {},
                menuItems = persistentListOf(),
            ),
            balanceBlockUM = TokenDetailsBalanceBlockUM.Loading(
                addFundsButton = TangemButtonUM(
                    text = resourceReference(R.string.actionbutton_addfunds_title),
                    iconStart = TangemIconUM.Icon(iconRes = CoreUiR.drawable.ic_arrow_down_24),
                    onClick = { },
                    isEnabled = true,
                    variant = TangemButton.Variant.Material,
                ),
                swapButton = TangemButtonUM(
                    text = resourceReference(R.string.actionbutton_swap_title),
                    iconStart = TangemIconUM.Icon(iconRes = CoreUiR.drawable.ic_exchange_default_24),
                    onClick = { },
                    isEnabled = false,
                    variant = TangemButton.Variant.Material,
                ),
                transferButton = TangemButtonUM(
                    text = resourceReference(R.string.actionbutton_transfer_title),
                    iconStart = TangemIconUM.Icon(iconRes = CoreUiR.drawable.ic_arrow_up_24),
                    onClick = { },
                    isEnabled = true,
                    variant = TangemButton.Variant.Material,
                ),
                tokenBalanceTypeUM = TokenBalanceTypeUM.Single,
                currencyIconState = CurrencyIconState.Loading,
            ),
            notifications = persistentListOf(),
            earnBlockState = null,
            marketPriceBlockState = MarketPriceBlockState.Loading(currencySymbol = ""),
            pullToRefreshConfig = PullToRefreshConfig(
                isRefreshing = false,
                onRefresh = {},
            ),
            isBalanceHidden = false,
            isMarketPriceAvailable = false,
            addFundsUM = AddFundsUM.Loading,
            transferUM = TransferUM.Loading,
            zeroBalanceActionsUM = ZeroBalanceActionsUM.Loading,
        )
    }
}