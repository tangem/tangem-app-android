package com.tangem.features.mcp.impl.pair.model

import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Leaves out the wallets an agent can't be given, so the selector never offers them. */
internal class LinkableWalletsPortfolioFetcher(
    private val delegate: PortfolioFetcher,
    private val canBeLinked: (UserWallet) -> Boolean,
) : PortfolioFetcher by delegate {

    override val data: Flow<PortfolioFetcher.Data> = delegate.data.map { data ->
        data.copy(balances = data.balances.filterValues { balance -> canBeLinked(balance.userWallet) })
    }
}