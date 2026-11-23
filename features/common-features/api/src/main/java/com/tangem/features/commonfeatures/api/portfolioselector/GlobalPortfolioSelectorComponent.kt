package com.tangem.features.commonfeatures.api.portfolioselector

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWallet

/** The [PortfolioSelectorComponent] sheet shown over any screen. Created once by the root component. */
interface GlobalPortfolioSelectorComponent : ComposableContentComponent {

    interface Factory : ComponentFactory<Unit, GlobalPortfolioSelectorComponent>
}

/**
 * Shows the sheet of [GlobalPortfolioSelectorComponent], for callers that have no screen to host
 * a [PortfolioSelectorComponent] themselves.
 */
interface PortfolioSelectorRequester {

    /**
     * Suspends until the user picks. Returns the picked accounts — in wallet-selection mode the picked wallet's main
     * account — or an empty set when the sheet is dismissed or taken over by a newer request.
     */
    suspend fun select(request: Request): Set<AccountId>

    /**
     * The same knobs a host sets on [PortfolioSelectorComponent.Params] and [PortfolioSelectorController].
     *
     * @property isEnabled see [PortfolioSelectorController.isEnabled]
     * @property walletBadge see [PortfolioSelectorController.walletBadge]
     */
    data class Request(
        val fetcherMode: PortfolioFetcher.Mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = false),
        val settings: PortfolioSelectorComponent.Settings = PortfolioSelectorComponent.Settings(),
        val isEnabled: (UserWallet, AccountStatus) -> Boolean = { _, _ -> true },
        val walletBadge: (UserWallet) -> TextReference? = { null },
    )
}