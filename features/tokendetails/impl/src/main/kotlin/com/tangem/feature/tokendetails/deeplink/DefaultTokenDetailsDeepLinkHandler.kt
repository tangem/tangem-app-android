package com.tangem.feature.tokendetails.deeplink

import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.ACCOUNT_ID_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.DERIVATION_PATH_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.NETWORK_ID_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.TOKEN_ID_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.TRANSACTION_ID_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.TYPE_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.WALLET_ID_KEY
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.pushOrReplaceCurrent
import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.account.fetcher.SingleAccountListFetcher
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.status.utils.CryptoCurrencyBalanceFetcher
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.domain.notifications.models.NotificationType
import com.tangem.domain.tokens.model.details.NavigationAction
import com.tangem.domain.tokens.wallet.WalletBalanceFetcher
import com.tangem.domain.txhistory.fetcher.AppTxHistoryFetcher
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.domain.wallets.usecase.ResolveAndSelectUserWalletUseCase
import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.jointaccount.compromised.JointAccountCompromisedAlert
import com.tangem.features.pushnotifications.api.analytics.PushNotificationAnalyticEvents
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.wallet.deeplink.WalletDeepLinkActionTrigger
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@Suppress("LongParameterList")
internal class DefaultTokenDetailsDeepLinkHandler @Inject constructor(
    private val resolveAndSelectUserWalletUseCase: ResolveAndSelectUserWalletUseCase,
    private val cryptoCurrencyBalanceFetcher: CryptoCurrencyBalanceFetcher,
    private val tokenDetailsDeepLinkActionTrigger: TokenDetailsDeepLinkActionTrigger,
    private val walletDeepLinkActionTrigger: WalletDeepLinkActionTrigger,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val walletBalanceFetcher: WalletBalanceFetcher,
    private val singleAccountListSupplier: SingleAccountListSupplier,
    private val singleAccountListFetcher: SingleAccountListFetcher,
    private val jointAccountCompromisedAlert: JointAccountCompromisedAlert,
    private val appTxHistoryFetcher: AppTxHistoryFetcher,
) : DeepLinkHandler, TokenDetailsDeepLinkHandler {

    override fun handle(request: DeepLinkRequest) {
        handleDeepLink(
            scope = request.scope,
            router = request.router,
            queryParams = request.queryParams,
            isFromOnNewIntent = request.isFromOnNewIntent,
        )
    }

    private fun handleDeepLink(
        scope: CoroutineScope,
        router: Router,
        queryParams: Map<String, String>,
        isFromOnNewIntent: Boolean,
    ) {
        val networkId = queryParams[NETWORK_ID_KEY]
        val tokenId = queryParams[TOKEN_ID_KEY]
        val type = NotificationType.getType(queryParams[TYPE_KEY])
        val transactionId = queryParams[TRANSACTION_ID_KEY]
        val walletId = queryParams[WALLET_ID_KEY]
        val accountId = queryParams[ACCOUNT_ID_KEY]

        scope.launch {
            val userWallet = resolveUserWallet(router, walletId) ?: return@launch

            val cryptoCurrency = resolveCryptoCurrency(
                userWallet = userWallet,
                networkId = networkId,
                tokenId = tokenId,
                accountId = accountId,
                derivationPath = queryParams[DERIVATION_PATH_KEY],
                isFromOnNewIntent = isFromOnNewIntent,
            )

            if (cryptoCurrency == null) {
                TangemLogger.e(
                    """
                        Could not get crypto currency for
                        |- $NETWORK_ID_KEY: $networkId
                        |- $TOKEN_ID_KEY: $tokenId
                    """.trimIndent(),
                )
                // Token is not in the response (not indexed yet / backend error): go to main, do not add.
                router.popTo(WalletFeatureEntry)
                return@launch
            }

            analyticsEventHandler.send(PushNotificationAnalyticEvents.NotificationOpened(type.name))

            val isCompromised = accountId != null && jointAccountCompromisedAlert.showIfCompromised(
                userWalletId = userWallet.walletId,
                accountId = accountId,
            )
            if (isCompromised) {
                router.popTo(WalletFeatureEntry)
                return@launch
            }

            if (userWallet.isMultiCurrency) {
                // Read by id alone and stored under this wallet: never fall back to the selected one
                if (walletId != null) {
                    refreshVaultWithdrawal(
                        userWalletId = userWallet.walletId,
                        currency = cryptoCurrency,
                        type = type,
                        transactionId = transactionId,
                    )
                }
                openTokenDetails(
                    router = router,
                    userWalletId = userWallet.walletId,
                    currency = cryptoCurrency,
                    type = type,
                    transactionId = transactionId,
                )
            } else {
                walletDeepLinkActionTrigger.selectWallet(userWallet.walletId)
            }

            if (transactionId != null) openHistoryDetails(type = type, transactionId = transactionId)
            if (isFromOnNewIntent) fetchCurrency(userWallet, cryptoCurrency)
        }
    }

    /** The row may have been stored before the change the push is about; the screens it opens read it from the DB */
    private fun refreshVaultWithdrawal(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        type: NotificationType,
        transactionId: String?,
    ) {
        if (transactionId == null || !type.isVaultWithdrawal) return

        appTxHistoryFetcher(
            TxHistoryFetchTrigger.EarnVaultTransactionPush(
                walletId = userWalletId,
                currency = currency,
                transactionId = transactionId,
            ),
        )
    }

    /** A vault row's id is the vault operation id */
    private suspend fun openHistoryDetails(type: NotificationType, transactionId: String) {
        when (type) {
            NotificationType.SwapStatus,
            NotificationType.OnrampStatus,
            NotificationType.VaultWithdrawalReturned,
            -> tokenDetailsDeepLinkActionTrigger.trigger(transactionId)
            NotificationType.VaultWithdrawalCompleted,
            NotificationType.JointTx,
            NotificationType.Promo,
            NotificationType.IncomeTransactions,
            NotificationType.JointMembers,
            NotificationType.JointOverview,
            NotificationType.JointTxSent,
            NotificationType.JointTokens,
            NotificationType.SupportMessage,
            NotificationType.Unknown,
            -> Unit
        }
    }

    private fun openTokenDetails(
        router: Router,
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        type: NotificationType,
        transactionId: String?,
    ) {
        val tokenDetails = TokenDetailsFeatureEntry(
            userWalletId = userWalletId,
            currency = currency,
            navigationAction = navigationActionFor(type = type, transactionId = transactionId),
        )
        val overTokenDetails = entryOverTokenDetails(
            type = type,
            userWalletId = userWalletId,
            currency = currency,
            transactionId = transactionId,
        )
        router.navigate(
            transformer = { stack -> stack.pushOrReplaceCurrent(tokenDetails) + listOfNotNull(overTokenDetails) },
            onComplete = { walletDeepLinkActionTrigger.selectWallet(userWalletId) },
        )
    }

    private fun entryOverTokenDetails(
        type: NotificationType,
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        transactionId: String?,
    ): Route? {
        if (transactionId == null || type != NotificationType.VaultWithdrawalCompleted) return null

        return EarnFeatureEntry(
            userWalletId = userWalletId,
            cryptoCurrency = currency,
            source = EarnFeatureEntry.Source.Deeplink,
            start = EarnFeatureEntry.Start.FinishedTx(transactionId = transactionId),
        )
    }

    /**
     * A push about a joint operation opens its sheet whether the operation is still collecting signatures or has
     * already finished: the sheet shows a finished one as its history record.
     */
    private fun navigationActionFor(type: NotificationType, transactionId: String?): NavigationAction? {
        val isJointOperationPush = type == NotificationType.JointTx || type == NotificationType.JointTxSent
        if (transactionId == null || !isJointOperationPush) return null

        return NavigationAction.JointOperation(operationId = transactionId)
    }

    /**
     * Resolves the target currency for the deeplink: refreshes the portfolio when needed and searches for the token.
     *
     * A multi-currency link needs both [networkId] and [tokenId] to match a token; a malformed link can never match,
     * so we skip the refresh/await entirely to avoid wasted backend work and return immediately for the redirect.
     */
    private suspend fun resolveUserWallet(router: Router, walletId: String?): UserWallet? {
        val userWalletId = walletId?.let(UserWalletId::fromHexOrNull)
        if (walletId != null && userWalletId == null) {
            TangemLogger.e("Malformed $WALLET_ID_KEY in token details deeplink")
            router.popTo(WalletFeatureEntry)
            return null
        }
        return resolveAndSelectUserWalletUseCase(userWalletId)
    }

    private suspend fun resolveCryptoCurrency(
        userWallet: UserWallet,
        networkId: String?,
        tokenId: String?,
        accountId: String?,
        derivationPath: String?,
        isFromOnNewIntent: Boolean,
    ): CryptoCurrency? {
        if (userWallet.isMultiCurrency && (networkId.isNullOrBlank() || tokenId.isNullOrBlank())) return null

        val wasRefreshed = refreshAccountsIfNeeded(userWallet, isFromOnNewIntent)
        return findCryptoCurrency(
            userWallet = userWallet,
            networkId = networkId,
            tokenId = tokenId,
            accountId = accountId,
            derivationPath = derivationPath,
            awaitOnMiss = wasRefreshed,
        )
    }

    /**
     * Refreshes wallet accounts so a token just added on the backend appears in the local portfolio.
     *
     * Only when the app was open on push tap ([isFromOnNewIntent]) and the wallet is multi-currency:
     * on cold start the fresh list is already loaded by the regular auth flow, and single-currency
     * wallets have a fixed token. The fetch is best-effort — on failure we fall through and try the
     * current cache, so existing tokens (e.g. swap/onramp pushes) still open without regression.
     *
     * @return `true` only when a refresh was actually performed and succeeded. Waiting for the refreshed
     * list (see [awaitCryptoCurrency]) makes sense only in that case; otherwise there is nothing to wait for.
     */
    private suspend fun refreshAccountsIfNeeded(userWallet: UserWallet, isFromOnNewIntent: Boolean): Boolean {
        if (isFromOnNewIntent && userWallet.isMultiCurrency) {
            return singleAccountListFetcher(SingleAccountListFetcher.Params(userWalletId = userWallet.walletId))
                .onLeft { TangemLogger.e("Error on refreshing wallet accounts", it) }
                .isRight()
        }
        return false
    }

    private suspend fun fetchCurrency(userWallet: UserWallet, cryptoCurrency: CryptoCurrency) {
        val isMultiCurrency = userWallet.isMultiCurrency
        when {
            isMultiCurrency -> cryptoCurrencyBalanceFetcher(
                userWalletId = userWallet.walletId,
                currency = cryptoCurrency,
            )
            !isMultiCurrency -> walletBalanceFetcher(
                params = WalletBalanceFetcher.Params(userWalletId = userWallet.walletId),
            )
        }
    }

    private suspend fun findCryptoCurrency(
        userWallet: UserWallet,
        networkId: String?,
        tokenId: String?,
        accountId: String?,
        derivationPath: String?,
        awaitOnMiss: Boolean,
    ): CryptoCurrency? {
        if (!userWallet.isMultiCurrency) {
            return singleAccountListSupplier.getSyncOrNull(userWalletId = userWallet.walletId)
                ?.mainAccount?.cryptoCurrencies?.first()
        }

        val isAccountScoped = !accountId.isNullOrBlank()
        val find = { currencies: List<CryptoCurrency> ->
            findCurrency(
                currencies = currencies,
                networkId = networkId,
                tokenId = tokenId,
                derivationPath = derivationPath,
                isAccountScoped = isAccountScoped,
            )
        }

        val cachedCurrencies = singleAccountListSupplier.getSyncOrNull(userWallet.walletId)?.currenciesFor(accountId)
        val cachedMatch = cachedCurrencies?.let(find)
        if (cachedMatch != null) return cachedMatch

        if (!awaitOnMiss) return null

        return awaitCryptoCurrency(userWallet.walletId, accountId, find)
    }

    private fun findCurrency(
        currencies: List<CryptoCurrency>,
        networkId: String?,
        tokenId: String?,
        derivationPath: String?,
        isAccountScoped: Boolean,
    ): CryptoCurrency? {
        val exactMatch = currencies.firstOrNull { it.matches(networkId, tokenId, derivationPath) }
        if (exactMatch != null || !isAccountScoped) return exactMatch
        return currencies.firstOrNull { it.matchesIgnoringDerivation(networkId, tokenId) }
    }

    private suspend fun awaitCryptoCurrency(
        userWalletId: UserWalletId,
        accountId: String?,
        find: (List<CryptoCurrency>) -> CryptoCurrency?,
    ): CryptoCurrency? = withTimeoutOrNull(TOKEN_APPEARANCE_TIMEOUT_MILLIS) {
        singleAccountListSupplier(userWalletId)
            .mapNotNull { accountList -> find(accountList.currenciesFor(accountId)) }
            .firstOrNull()
    }

    /**
     * [AccountList.flattenCurrencies] deliberately excludes [Account.Joint] (its currencies must never reach the
     * regular send/swap/staking flows). A joint-account push always carries [accountId], so when present we look up
     * that specific account directly instead, bypassing the exclusion for this read-only deeplink resolution.
     */
    private fun AccountList.currenciesFor(accountId: String?): List<CryptoCurrency> {
        if (accountId.isNullOrBlank()) return flattenCurrencies()
        return (accounts.firstOrNull { it.accountId.value == accountId } as? Account.CryptoPortfolio)
            ?.cryptoCurrencies
            .orEmpty()
    }

    private fun CryptoCurrency.matches(networkId: String?, tokenId: String?, derivationPath: String?): Boolean {
        val isDerivation = if (derivationPath.isNullOrBlank()) {
            network.derivationPath is Network.DerivationPath.Card
        } else {
            derivationPath == network.derivationPath.value
        }
        return matchesIgnoringDerivation(networkId, tokenId) && isDerivation
    }

    private fun CryptoCurrency.matchesIgnoringDerivation(networkId: String?, tokenId: String?): Boolean {
        val isNetwork = network.rawId.equals(networkId, ignoreCase = true)
        val isCurrency = id.rawCurrencyId?.value?.equals(tokenId, ignoreCase = true) == true
        return isNetwork && isCurrency
    }

    private companion object {
        const val TOKEN_APPEARANCE_TIMEOUT_MILLIS = 3_000L
    }
}