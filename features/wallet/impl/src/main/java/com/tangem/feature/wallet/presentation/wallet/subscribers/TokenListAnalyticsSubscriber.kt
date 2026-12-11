package com.tangem.feature.wallet.presentation.wallet.subscribers

import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.feature.wallet.presentation.wallet.analytics.utils.TokenListAnalyticsSender
import com.tangem.feature.wallet.presentation.wallet.state.WalletStateController
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.onEach

/**
 * Subscriber that monitors account list changes and sends token list analytics
 * when the total fiat balance or the number of currencies changes.
 *
[REDACTED_AUTHOR]
 */
internal class TokenListAnalyticsSubscriber @AssistedInject constructor(
    @Assisted override val userWallet: UserWallet,
    override val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val stateHolder: WalletStateController,
    private val tokenListAnalyticsSender: TokenListAnalyticsSender,
) : BasicWalletSubscriber() {

    // The trace sees every update: the end of loading can leave the total and the tokens count unchanged
    override fun create(coroutineScope: CoroutineScope): Flow<*> = getAccountStatusListFlow()
        .onEach(::trackBalanceLoading)
        .distinctUntilChangedBy { it.totalFiatBalance to it.flattenCurrencies().size }
        .onEach(::sendTokenListAnalytics)

    private suspend fun trackBalanceLoading(accountStatusList: AccountStatusList) {
        tokenListAnalyticsSender.trackBalanceLoading(
            displayedUiState = stateHolder.getWalletStateIfSelected(userWallet.walletId),
            userWalletId = userWallet.walletId,
            totalFiatBalance = accountStatusList.totalFiatBalance,
            flattenCurrencies = accountStatusList.flattenCurrencies(),
        )
    }

    private suspend fun sendTokenListAnalytics(accountStatusList: AccountStatusList) {
        val displayedState = stateHolder.getWalletStateIfSelected(userWallet.walletId)

        val flattenCurrencies = accountStatusList.flattenCurrencies()
        tokenListAnalyticsSender.send(
            displayedUiState = displayedState,
            userWallet = userWallet,
            flattenCurrencies = flattenCurrencies,
            totalFiatBalance = accountStatusList.totalFiatBalance,
        )
    }

    @AssistedFactory
    interface Factory {
        fun create(userWallet: UserWallet): TokenListAnalyticsSubscriber
    }
}