package com.tangem.features.feed.components.market.details.portfolioblock.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.extensions.TextReference

@Immutable
internal sealed interface PortfolioBlockUM {

    data object Hidden : PortfolioBlockUM

    data class AddToken(
        val tokenIcon: CurrencyIconState,
        val onAddClick: () -> Unit,
    ) : PortfolioBlockUM

    data class Content(
        val totalBalance: TextReference,
        val tokensInPortfolioCount: Int,
        val tokenIcon: CurrencyIconState,
        val tokenName: String,
        val tokenSymbol: String,
        val isBalanceHidden: Boolean,
        val onRowClick: () -> Unit,
        val onAddFundsClick: () -> Unit,
    ) : PortfolioBlockUM

    data class GetToken(
        val tokenName: String,
        val onClick: () -> Unit,
    ) : PortfolioBlockUM

    data class Funded(
        val totalBalance: TextReference,
        val isBalanceHidden: Boolean,
        val onRowClick: () -> Unit,
        val action: FundedAction,
    ) : PortfolioBlockUM

    sealed interface FundedAction {

        val onClick: () -> Unit

        data class Swap(override val onClick: () -> Unit) : FundedAction

        data class AddFunds(override val onClick: () -> Unit) : FundedAction
    }

    data class Unsupported(
        val tokenIcon: CurrencyIconState,
    ) : PortfolioBlockUM
}