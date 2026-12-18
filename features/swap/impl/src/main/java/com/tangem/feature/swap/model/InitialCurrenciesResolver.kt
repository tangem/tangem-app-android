package com.tangem.feature.swap.model

import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.domain.account.status.producer.SingleAccountStatusListProducer
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.exchange.RampStateManager
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketDepositAsset
import com.tangem.domain.polymarket.usecase.GetPredictionDepositCurrencyStatusesUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawSourceStatusUseCase
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.swap.models.isSwapTargetOnly
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.feature.swap.domain.account.AccountUnderlyingCurrencies
import com.tangem.features.swap.SwapComponent.Params.CurrencyPosition
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.extensions.orZero
import com.tangem.utils.isNullOrZero
import javax.inject.Inject
import kotlin.reflect.KClass

/**
 * Resolves the initial FROM and TO currencies when the swap screen opens.
 *
 * Selection rules when [initialCryptoCurrency][CryptoCurrency] is provided:
 * - [CurrencyPosition.FROM] — places the currency as FROM, TO is null.
 * - [CurrencyPosition.TO] — places the currency as TO, FROM is null.
 * - [CurrencyPosition.ANY] — auto-places based on availability and balance:
 *   - available with balance → FROM.
 *   - available without balance or unavailable without balance → TO,
 *     and the best candidate from the SAME account as the initial currency is selected as FROM
 *     (the search is scoped to that account only, not the whole portfolio).
 *   - unavailable with balance → FROM.
 *
 * When no initial currency is provided, selects the best token from crypto portfolio accounts:
 * 1. If available tokens with balance exist — the available token with the highest fiat balance.
 * 2. If available tokens exist but none have balance — the first token from the first account.
 * 3. If no available tokens exist but tokens with balance exist — the token with the highest fiat balance.
 * 4. If no tokens have balance — the first token from the first account.
 */
@Suppress("LargeClass")
internal class InitialCurrenciesResolver @Inject constructor(
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val rampStateManager: RampStateManager,
    private val accountUnderlyingCurrencies: AccountUnderlyingCurrencies,
    private val getPredictionDepositCurrencyStatusesUseCase: GetPredictionDepositCurrencyStatusesUseCase,
    private val getPredictionWithdrawSourceStatusUseCase: GetPredictionWithdrawSourceStatusUseCase,
) {

    /**
     * Orders currencies by the funds they hold: by fiat value first, then by the crypto amount — the only
     * dimension left for a currency whose quote has not arrived, since it reports no fiat value at all.
     */
    private val fundsComparator = compareBy<SwapCurrencyStatus>(
        { it.status.value.fiatAmount.orZero() },
        { it.status.value.amount.orZero() },
    )

    /**
     * Whether the currency holds funds. The crypto amount alone counts: a currency with a balance but without
     * a quote yet has no fiat value, and skipping it would silently hand the slot to an unrelated token.
     */
    private val SwapCurrencyStatus.hasBalance: Boolean
        get() = !status.value.fiatAmount.isNullOrZero() || !status.value.amount.isNullOrZero()

    /**
     * Resolves the initial FROM/TO currency pair for the swap screen.
     *
     * @param userWalletId the wallet to resolve currencies for
     * @param initialCryptoCurrency pre-selected currency, or null to auto-select
     * @param swapCurrencyPosition preferred position for the initial currency
     * @param accountFlow non-null when the swap screen was opened for an account top-up/withdraw flow;
     *  `null` for a regular swap. Determines both where [initialCryptoCurrency] is looked up
     *  (payment, prediction, Money or crypto portfolio accounts) and which account FROM auto-fill priority applies.
     *  For [AccountFlow.TopUp]: (a) the most-funded wallet token that is one of the account's own
     *  underlying currencies ([AccountUnderlyingCurrencies]), if it has a balance — this turns the operation
     *  into a same-wallet transfer; (b) otherwise the regular most-funded wallet token; (c) otherwise `null`
     *  (falls through to "Choose token"). For [AccountFlow.Withdraw]: the account's most-funded token. For
     *  [AccountFlow.PredictionWithdraw], [AccountFlow.CollectiblesWithdraw] and [AccountFlow.MoneyWithdraw]: the token of the account withdrawn from,
     *  always as FROM and never replaced by a portfolio token; for a Money withdrawal, only the Money account of
     *  the flow's currency is that account. For [AccountFlow.PredictionTopUp]:
     *  the most-funded wallet token the account accepts as a deposit as is, otherwise the portfolio auto-fill.
     *  For [AccountFlow.CollectiblesTopUp] and [AccountFlow.MoneyTopUp]: the most-funded wallet holding of the
     *  target account's own token, otherwise the portfolio auto-fill.
     * @param initialToCryptoCurrency optional currency to pre-select as TO. It is placed into the TO slot
     *  ONLY if it already exists in the user's crypto portfolio (and the TO slot wasn't filled otherwise);
     *  if the currency is not added to the wallet, the TO slot stays empty.
     * @return pair of (from, to) [SwapCurrencyStatus]; either or both may be null
     */
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        initialCryptoCurrency: CryptoCurrency?,
        swapCurrencyPosition: CurrencyPosition,
        accountFlow: AccountFlow?,
        initialToCryptoCurrency: CryptoCurrency? = null,
    ): Pair<SwapCurrencyStatus?, SwapCurrencyStatus?> {
        val isPaymentAccount = accountFlow is AccountFlow.TopUp || accountFlow is AccountFlow.Withdraw
        val isAccountWithdraw = accountFlow.withdrawnAccount != null
        val walletAccountList = getWalletAccountCurrencyStatusList(userWalletId, accountFlow)
        val cryptoPortfolioAccounts = walletAccountList.filterKeys { accountStatus ->
            accountStatus is AccountStatus.CryptoPortfolio
        }.mapKeys { (key, _) -> key as AccountStatus.CryptoPortfolio }
        val cryptoPaymentAccounts = walletAccountList.filterKeys { accountStatus ->
            accountStatus is AccountStatus.Payment
        }
        val withdrawSourceAccounts = walletAccountList.filterKeys { accountStatus ->
            accountFlow.withdrawsFrom(accountStatus.account)
        }

        val targetOnlyAccounts = walletAccountList.filterKeys { accountStatus ->
            accountStatus.account.isSwapTargetOnly(isWithdrawSource = accountFlow.withdrawsFrom(accountStatus.account))
        }

        val fromEligibleAccounts = cryptoPortfolioAccounts.filterKeys {
            !it.account.isSwapTargetOnly(isWithdrawSource = accountFlow.withdrawsFrom(it.account))
        }
        val cryptoCurrencyList = fromEligibleAccounts.values.flatten()
        val lookupAccounts = when {
            isPaymentAccount -> cryptoPaymentAccounts
            isAccountWithdraw -> withdrawSourceAccounts
            else -> cryptoPortfolioAccounts
        }

        val (from, to) = when {
            initialCryptoCurrency != null -> resolveInitialPair(
                initialCryptoCurrency = initialCryptoCurrency,
                swapCurrencyPosition = if (isAccountWithdraw) CurrencyPosition.FROM else swapCurrencyPosition,
                lookupAccounts = lookupAccounts,
                targetOnlyAccounts = targetOnlyAccounts,
                cryptoPortfolioAccounts = fromEligibleAccounts,
            )
            isAccountWithdraw -> null to null
            else -> selectCryptoCurrency(
                cryptoPortfolioAccountsMap = fromEligibleAccounts,
                cryptoCurrencyList = cryptoCurrencyList,
            ) to null
        }

        val resolvedTo = to ?: resolveExplicitToCurrency(
            initialToCryptoCurrency = initialToCryptoCurrency,
            from = from,
            cryptoPortfolioAccountsMap = cryptoPortfolioAccounts,
        )

        val prioritizedFrom = resolveAccountFlowFromPriority(
            accountFlow = accountFlow,
            from = from,
            to = resolvedTo,
            userWalletId = userWalletId,
            cryptoPortfolioAccounts = fromEligibleAccounts,
            accountFlowAccounts = lookupAccounts,
        )

        // Add funds anchors TO to the account, but passes in its legacy currency, which a multichain account
        // may not hold: fall back to the account's own tokens instead of leaving the slot empty.
        val anchoredTo = if (accountFlow is AccountFlow.TopUp) {
            resolvedTo ?: mostFundedAccountCurrency(cryptoPaymentAccounts)
        } else {
            resolvedTo
        }

        return prioritizedFrom to anchoredTo
    }

    /**
     * Places [initialCryptoCurrency] into its slot. A currency of a [target-only][isSwapTargetOnly] account goes
     * to TO whatever position was asked for, and FROM is auto-filled from the portfolio — the entry point can
     * only have meant "fund this".
     */
    private fun resolveInitialPair(
        initialCryptoCurrency: CryptoCurrency,
        swapCurrencyPosition: CurrencyPosition,
        lookupAccounts: Map<out AccountStatus, List<SwapCurrencyStatus>>,
        targetOnlyAccounts: Map<out AccountStatus, List<SwapCurrencyStatus>>,
        cryptoPortfolioAccounts: Map<AccountStatus.CryptoPortfolio, List<SwapCurrencyStatus>>,
    ): Pair<SwapCurrencyStatus?, SwapCurrencyStatus?> {
        val targetOnly = targetOnlyAccounts.findCurrency(initialCryptoCurrency)
        if (targetOnly != null) {
            return selectCryptoCurrency(
                cryptoPortfolioAccountsMap = cryptoPortfolioAccounts,
                cryptoCurrencyList = cryptoPortfolioAccounts.values.flatten(),
            ) to targetOnly
        }

        val selected = lookupAccounts.findCurrency(initialCryptoCurrency) ?: return null to null

        return placeSelectedCurrency(
            selectedSwapCurrencyStatus = selected,
            swapCurrencyPosition = swapCurrencyPosition,
            cryptoPortfolioAccountsMap = cryptoPortfolioAccounts,
        )
    }

    private fun Map<out AccountStatus, List<SwapCurrencyStatus>>.findCurrency(
        currency: CryptoCurrency,
    ): SwapCurrencyStatus? = firstNotNullOfOrNull { (_, currencyList) ->
        currencyList.firstOrNull { it.currency.id == currency.id }
    }

    /**
     * The account's own token holding the most funds, preferring one the user can actually swap. Used wherever
     * the entry point's currency is only an intent: it is the account's hardcoded legacy currency, which a
     * multichain account may not hold at all.
     */
    private fun mostFundedAccountCurrency(
        accountCurrencies: Map<out AccountStatus, List<SwapCurrencyStatus>>,
    ): SwapCurrencyStatus? = accountCurrencies.values.flatten()
        .maxWithOrNull(compareBy<SwapCurrencyStatus> { it.isAvailableForSwap }.then(fundsComparator))

    /**
     * @param to the resolved destination; a collectibles or money top-up looks for the same token in the wallet
     * @param accountFlowAccounts the accounts the flow anchors; a withdrawal draws FROM from their most-funded token
     * @return the flow's own FROM priority, or [from] when the flow has none
     */
    @Suppress("LongParameterList")
    private suspend fun resolveAccountFlowFromPriority(
        accountFlow: AccountFlow?,
        from: SwapCurrencyStatus?,
        to: SwapCurrencyStatus?,
        userWalletId: UserWalletId,
        cryptoPortfolioAccounts: Map<AccountStatus.CryptoPortfolio, List<SwapCurrencyStatus>>,
        accountFlowAccounts: Map<out AccountStatus, List<SwapCurrencyStatus>>,
    ): SwapCurrencyStatus? = when (accountFlow) {
        is AccountFlow.TopUp -> resolveAccountTopUpFromPriority(
            userWalletId = userWalletId,
            cryptoPortfolioAccounts = cryptoPortfolioAccounts,
            cryptoCurrencyList = cryptoPortfolioAccounts.values.flatten(),
        )
        is AccountFlow.Withdraw,
        is AccountFlow.PredictionWithdraw,
        is AccountFlow.CollectiblesWithdraw,
        is AccountFlow.MoneyWithdraw,
        ->
            mostFundedAccountCurrency(accountFlowAccounts) ?: from
        is AccountFlow.PredictionTopUp -> resolvePredictionTopUpFromPriority(
            userWalletId = userWalletId,
            cryptoCurrencyList = cryptoPortfolioAccounts.values.flatten(),
        ) ?: from
        is AccountFlow.CollectiblesTopUp, is AccountFlow.MoneyTopUp -> resolveSameTokenFromPriority(
            target = to,
            cryptoCurrencyList = cryptoPortfolioAccounts.values.flatten(),
        ) ?: from
        null -> from
    }

    /**
     * Account top-up FROM auto-fill priority: (a) the most-funded wallet token that is one of the
     * account's own underlying currencies, if it holds a balance (the swap then becomes a same-wallet
     * transfer); (b) otherwise the regular most-funded wallet token; (c) otherwise `null`.
     */
    private suspend fun resolveAccountTopUpFromPriority(
        userWalletId: UserWalletId,
        cryptoPortfolioAccounts: Map<AccountStatus.CryptoPortfolio, List<SwapCurrencyStatus>>,
        cryptoCurrencyList: List<SwapCurrencyStatus>,
    ): SwapCurrencyStatus? {
        val hood = accountUnderlyingCurrencies.get(userWalletId)
        val hoodMatch = cryptoCurrencyList
            .filter { walletToken -> hood.any { it.currency.isSameTokenAs(walletToken.currency) } }
            .filter { it.hasBalance }
            .maxWithOrNull(fundsComparator)

        return hoodMatch ?: selectCryptoCurrency(
            cryptoPortfolioAccountsMap = cryptoPortfolioAccounts,
            cryptoCurrencyList = cryptoCurrencyList,
        )
    }

    /** @return the most-funded wallet token the prediction account accepts as a deposit as is, if any holds funds */
    private suspend fun resolvePredictionTopUpFromPriority(
        userWalletId: UserWalletId,
        cryptoCurrencyList: List<SwapCurrencyStatus>,
    ): SwapCurrencyStatus? {
        val depositAssets = getPredictionDepositCurrencyStatusesUseCase(userWalletId).mapNotNull { deposit ->
            PolymarketDepositAsset.CATALOG.firstOrNull { it.isAssetOf(deposit.currency) }
        }

        return cryptoCurrencyList
            .filter { walletToken -> depositAssets.any { it.isAssetOf(walletToken.currency) } }
            .filter { it.hasBalance }
            .maxWithOrNull(fundsComparator)
    }

    /** @return the most-funded wallet holding of the token the [target] account keeps, if any holds funds */
    private fun resolveSameTokenFromPriority(
        target: SwapCurrencyStatus?,
        cryptoCurrencyList: List<SwapCurrencyStatus>,
    ): SwapCurrencyStatus? {
        val targetCurrency = target?.currency ?: return null

        return cryptoCurrencyList
            .filter { it.currency.isSameTokenAs(targetCurrency) }
            .filter { it.hasBalance }
            .maxWithOrNull(fundsComparator)
    }

    /**
     * Resolves the optional explicit TO currency, but only if it is already present in the user's crypto
     * portfolio. An exact [CryptoCurrency.ID] match wins first: the caller then meant one specific account's
     * token, and the same token as FROM is a transfer between accounts rather than a duplicate. Without such a
     * match the currency carries no account, so it falls back to token identity ([isSameTokenAs]), preferring
     * the instance from the FROM account and never returning the same token as FROM.
     */
    private fun resolveExplicitToCurrency(
        initialToCryptoCurrency: CryptoCurrency?,
        from: SwapCurrencyStatus?,
        cryptoPortfolioAccountsMap: Map<AccountStatus.CryptoPortfolio, List<SwapCurrencyStatus>>,
    ): SwapCurrencyStatus? {
        if (initialToCryptoCurrency == null) return null

        val portfolioCurrencies = cryptoPortfolioAccountsMap.values.flatten()
        val exactMatch = portfolioCurrencies.firstOrNull { status ->
            status.currency.id == initialToCryptoCurrency.id && !status.isSameSlotAs(from)
        }
        if (exactMatch != null) return exactMatch

        val fromCurrency = from?.currency
        fun matches(status: SwapCurrencyStatus): Boolean {
            return status.currency.isSameTokenAs(initialToCryptoCurrency) &&
                (fromCurrency == null || !status.currency.isSameTokenAs(fromCurrency))
        }

        val fromAccountMatch = from?.account?.accountId?.let { fromAccountId ->
            cryptoPortfolioAccountsMap.entries
                .firstOrNull { (accountStatus, _) -> accountStatus.account.accountId == fromAccountId }
                ?.value
                ?.firstOrNull(::matches)
        }

        return fromAccountMatch ?: portfolioCurrencies.firstOrNull(::matches)
    }

    /** Whether the status is literally the FROM slot: the same currency in the same account. */
    private fun SwapCurrencyStatus.isSameSlotAs(from: SwapCurrencyStatus?): Boolean {
        if (from == null) return false

        return currency.id == from.currency.id && account.accountId == from.account.accountId
    }

    /**
     * Builds a map of [AccountStatus] to their [SwapCurrencyStatus] lists,
     * enriching each currency with its swap availability from [RampStateManager].
     */
    private suspend fun getWalletAccountCurrencyStatusList(
        userWalletId: UserWalletId,
        accountFlow: AccountFlow?,
    ): Map<AccountStatus, List<SwapCurrencyStatus>> {
        val userWallet = getUserWalletUseCase(userWalletId).getOrNull() ?: return emptyMap()

        val walletAccountCurrencyStatuses = singleAccountStatusListSupplier.getSyncOrNull(
            SingleAccountStatusListProducer.Params(userWalletId),
        )?.accountStatuses.orEmpty()

        return walletAccountCurrencyStatuses.associateWith { accountStatus ->
            val currencyStatuses = when (accountStatus) {
                is AccountStatus.Personal -> accountStatus.flattenCurrencies()
                is AccountStatus.Payment -> getPaymentAccountCurrencies(accountStatus)
                is AccountStatus.Money -> listOfNotNull(
                    (accountStatus.value as? MoneyAccountStatusValue.Account)?.cryptoCurrencyStatus,
                )
                is AccountStatus.Prediction -> getPredictionAccountCurrencies(
                    userWalletId = userWalletId,
                    accountStatus = accountStatus,
                    accountFlow = accountFlow,
                )
                is AccountStatus.Collectibles -> listOfNotNull(accountStatus.value.cryptoCurrencyStatus)
                is AccountStatus.Joint -> accountStatus.flattenCurrencies()
            }
            val availabilityStates = rampStateManager.availableForSwap(
                userWalletId,
                currencyStatuses.map { it.currency },
            )
            currencyStatuses.map { cryptoCurrencyStatus ->
                SwapCurrencyStatus(
                    userWallet = userWallet,
                    account = accountStatus.account,
                    status = cryptoCurrencyStatus,
                    isAvailableForSwap = availabilityStates[cryptoCurrencyStatus.currency] ==
                        ScenarioUnavailabilityReason.None,
                )
            }
        }
    }

    private suspend fun getPredictionAccountCurrencies(
        userWalletId: UserWalletId,
        accountStatus: AccountStatus.Prediction,
        accountFlow: AccountFlow?,
    ): List<CryptoCurrencyStatus> {
        if (accountFlow is AccountFlow.PredictionWithdraw) {
            return listOfNotNull(getPredictionWithdrawSourceStatusUseCase(userWalletId, accountStatus.value))
        }

        return listOfNotNull((accountStatus.value as? PredictionAccountStatusValue.Active)?.cryptoCurrencyStatus)
    }

    /** Every currency the payment account is issued on — the same set the token selector lists. */
    private fun getPaymentAccountCurrencies(accountStatus: AccountStatus.Payment): List<CryptoCurrencyStatus> {
        return when (val statusValue = accountStatus.value) {
            is PaymentAccountStatusValue.Loaded -> statusValue.cryptoCurrencyStatuses
            is PaymentAccountStatusValue.Deactivated -> statusValue.cryptoCurrencyStatuses
            else -> emptyList()
        }
    }

    /**
     * Places the [selectedSwapCurrencyStatus] into the FROM or TO slot based on [swapCurrencyPosition].
     *
     * For [CurrencyPosition.ANY], the position is determined by availability and balance:
     * currencies that are available with balance go to FROM; otherwise, the selected currency
     * goes to TO and a best-candidate FROM is resolved via [selectCryptoCurrency] — scoped to the
     * SAME account that the selected currency belongs to, so we never pull a FROM candidate from a
     * different account in the portfolio.
     */
    private fun placeSelectedCurrency(
        selectedSwapCurrencyStatus: SwapCurrencyStatus,
        swapCurrencyPosition: CurrencyPosition,
        cryptoPortfolioAccountsMap: Map<AccountStatus.CryptoPortfolio, List<SwapCurrencyStatus>>,
    ): Pair<SwapCurrencyStatus?, SwapCurrencyStatus?> {
        return when (swapCurrencyPosition) {
            CurrencyPosition.FROM -> {
                selectedSwapCurrencyStatus to null
            }
            CurrencyPosition.TO -> {
                null to selectedSwapCurrencyStatus
            }
            CurrencyPosition.ANY -> {
                val isAvailable = selectedSwapCurrencyStatus.isAvailableForSwap
                val hasFiatBalance = !selectedSwapCurrencyStatus.status.value.fiatAmount.isNullOrZero()
                if (isAvailable && hasFiatBalance) {
                    selectedSwapCurrencyStatus to null
                } else if (isAvailable || !hasFiatBalance) {
                    val selectedCurrency = selectedSwapCurrencyStatus.currency
                    val selectedAccountId = selectedSwapCurrencyStatus.account.accountId
                    val sameAccountEntry = cryptoPortfolioAccountsMap.entries
                        .firstOrNull { (accountStatus, _) -> accountStatus.account.accountId == selectedAccountId }

                    if (sameAccountEntry == null) {
                        null to selectedSwapCurrencyStatus
                    } else {
                        val scopedList = sameAccountEntry.value
                            .filterNot { it.currency.isSameTokenAs(selectedCurrency) }
                        selectCryptoCurrency(
                            cryptoPortfolioAccountsMap = mapOf(sameAccountEntry.key to scopedList),
                            cryptoCurrencyList = scopedList,
                        ) to selectedSwapCurrencyStatus
                    }
                } else {
                    selectedSwapCurrencyStatus to null
                }
            }
        }
    }

    /**
     * Checks whether two currencies refer to the same asset on the same network, regardless of the
     * owning account. Two instances of the same token in different accounts have distinct
     * [CryptoCurrency.ID] values (their derivation path differs), so id equality is not sufficient
     * to detect duplicates when auto-picking a FROM candidate.
     */
    private fun CryptoCurrency.isSameTokenAs(other: CryptoCurrency): Boolean {
        return id.rawNetworkId == other.id.rawNetworkId &&
            id.contractAddress.equals(
                other = other.id.contractAddress,
                ignoreCase = BlockchainUtils.isCaseInsensitiveContractAddress(network.rawId),
            )
    }

    /**
     * Selects the best token from the crypto portfolio when no initial currency is specified.
     *
     * Prioritizes available-for-swap tokens. Among the candidates, picks the one with the highest
     * [fiatAmount][CryptoCurrencyStatus.Value.fiatAmount]. Falls back to the first token from the
     * first account if no candidate has a positive balance.
     */
    private fun selectCryptoCurrency(
        cryptoPortfolioAccountsMap: Map<AccountStatus.CryptoPortfolio, List<SwapCurrencyStatus>>,
        cryptoCurrencyList: List<SwapCurrencyStatus>,
    ): SwapCurrencyStatus? {
        return if (cryptoCurrencyList.isEmpty()) {
            null
        } else {
            val hasAvailable = cryptoCurrencyList.any { it.isAvailableForSwap }
            val candidates = if (hasAvailable) {
                cryptoCurrencyList.filter { it.isAvailableForSwap }
            } else {
                cryptoCurrencyList
            }
            candidates
                .filter { !it.status.value.fiatAmount.isNullOrZero() }
                .maxByOrNull { it.status.value.fiatAmount.orZero() }
                ?: cryptoPortfolioAccountsMap.entries.firstOrNull()?.value?.firstOrNull()
        }
    }
}

internal val AccountFlow?.withdrawnAccount: KClass<out Account>?
    get() = when (this) {
        is AccountFlow.PredictionWithdraw -> Account.Prediction::class
        is AccountFlow.MoneyWithdraw -> Account.Money::class
        is AccountFlow.CollectiblesWithdraw -> Account.Collectibles::class
        is AccountFlow.TopUp,
        is AccountFlow.Withdraw,
        is AccountFlow.PredictionTopUp,
        is AccountFlow.CollectiblesTopUp,
        is AccountFlow.MoneyTopUp,
        null,
        -> null
    }

internal fun AccountFlow?.withdrawsFrom(account: Account): Boolean = when (this) {
    is AccountFlow.MoneyWithdraw -> account is Account.Money && account.currency == currency
    else -> withdrawnAccount?.isInstance(account) == true
}