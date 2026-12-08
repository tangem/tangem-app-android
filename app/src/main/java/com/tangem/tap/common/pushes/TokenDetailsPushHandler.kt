package com.tangem.tap.common.pushes

import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.DERIVATION_PATH_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.NETWORK_ID_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.TOKEN_ID_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.TRANSACTION_ID_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.TYPE_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.WALLET_ID_KEY
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.domain.account.fetcher.SingleAccountListFetcher
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.domain.notifications.models.NotificationType
import com.tangem.domain.txhistory.fetcher.AppTxHistoryFetcher
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Handles a received token-details push (same payload as
 * [com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler]).
 *
 * When the app is open and the pushed token is not yet present in the wallet's portfolio (e.g. it was just added
 * on the backend), refreshes the wallet accounts so it appears locally — the open portfolio screen then updates
 * reactively via [SingleAccountListSupplier].
 */
@Suppress("LongParameterList")
class TokenDetailsPushHandler @Inject constructor(
    private val appCoroutineScope: AppCoroutineScope,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase,
    private val singleAccountListSupplier: SingleAccountListSupplier,
    private val singleAccountListFetcher: SingleAccountListFetcher,
    private val foregroundActivityProvider: ForegroundActivityProvider,
    private val appTxHistoryFetcher: AppTxHistoryFetcher,
) {

    fun handle(queryParams: Map<String, String>) {
        // Only when the app is open: a token just added on the backend should appear in the already-open portfolio.
        // On cold start the fresh list is loaded by the regular auth flow instead.
        if (foregroundActivityProvider.foregroundActivity == null) return
        appCoroutineScope.launch {
            refreshPortfolioIfTokenMissing(queryParams)
            refreshVaultWithdrawal(queryParams)
        }
    }

    internal suspend fun refreshPortfolioIfTokenMissing(queryParams: Map<String, String>) {
        val isPushedCurrency = pushedCurrencyMatcher(queryParams) ?: return
        val userWallet = resolveUnlockedMultiCurrencyWallet(queryParams[WALLET_ID_KEY]) ?: return

        if (portfolioCurrencies(userWallet).any(isPushedCurrency)) return

        singleAccountListFetcher(SingleAccountListFetcher.Params(userWalletId = userWallet.walletId))
            .onLeft { TangemLogger.e("Error on refreshing portfolio from push", it) }
    }

    internal suspend fun refreshVaultWithdrawal(queryParams: Map<String, String>) {
        if (!NotificationType.getType(queryParams[TYPE_KEY]).isVaultWithdrawal) return
        val transactionId = queryParams[TRANSACTION_ID_KEY] ?: return
        val isPushedCurrency = pushedCurrencyMatcher(queryParams) ?: return
        // Read by id alone and stored under this wallet: never fall back to the selected one
        val walletId = queryParams[WALLET_ID_KEY] ?: return
        val userWallet = resolveUnlockedMultiCurrencyWallet(walletId) ?: return
        val currency = portfolioCurrencies(userWallet).firstOrNull(isPushedCurrency) ?: return

        appTxHistoryFetcher(
            TxHistoryFetchTrigger.EarnVaultTransactionPush(
                walletId = userWallet.walletId,
                currency = currency,
                transactionId = transactionId,
            ),
        )
    }

    private fun pushedCurrencyMatcher(queryParams: Map<String, String>): ((CryptoCurrency) -> Boolean)? {
        val networkId = queryParams[NETWORK_ID_KEY] ?: return null
        val tokenId = queryParams[TOKEN_ID_KEY] ?: return null
        val derivationPath = queryParams[DERIVATION_PATH_KEY]
        return { it.matches(networkId = networkId, tokenId = tokenId, derivationPath = derivationPath) }
    }

    /** Only an unlocked multi-currency wallet has a token list to refresh or a history to sync */
    private fun resolveUnlockedMultiCurrencyWallet(walletId: String?): UserWallet? {
        return resolveUserWallet(walletId)?.takeIf { !it.isLocked && it.isMultiCurrency }
    }

    private suspend fun portfolioCurrencies(userWallet: UserWallet): List<CryptoCurrency> {
        return singleAccountListSupplier.getSyncOrNull(userWallet.walletId)?.flattenCurrencies().orEmpty()
    }

    private fun resolveUserWallet(walletId: String?): UserWallet? {
        val userWalletId = walletId?.let(::UserWalletId)
        return if (userWalletId != null) {
            getUserWalletUseCase(userWalletId).getOrNull()
        } else {
            getSelectedWalletSyncUseCase().getOrNull()
        }
    }

    private fun CryptoCurrency.matches(networkId: String, tokenId: String, derivationPath: String?): Boolean {
        val isNetwork = network.rawId.equals(networkId, ignoreCase = true)
        val isCurrency = id.rawCurrencyId?.value?.equals(tokenId, ignoreCase = true) == true
        val isDefaultDerivation = network.derivationPath is Network.DerivationPath.Card
        val isCustomDerivation = derivationPath?.equals(network.derivationPath.value) == true
        return isNetwork && isCurrency && (isDefaultDerivation || isCustomDerivation)
    }
}