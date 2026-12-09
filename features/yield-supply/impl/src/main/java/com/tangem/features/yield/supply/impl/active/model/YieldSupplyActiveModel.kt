package com.tangem.features.yield.supply.impl.active.model

import arrow.core.getOrElse
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.common.TangemBlogUrlBuilder
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.popToOrReplaceCurrent
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.currency.isJoint
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.features.onramp.deeplink.resolveMarketingDeeplink
import com.tangem.features.onramp.deeplink.toContextualRoute
import com.tangem.domain.marketing.models.MarketingScreen
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.domain.yield.supply.models.YieldBoostStatus
import com.tangem.domain.yield.supply.promo.usecase.GetYieldBoostStatusUseCase
import com.tangem.domain.yield.supply.usecase.*
import com.tangem.features.marketing.api.MarketingBannerRequest
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyActiveComponent
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.features.yield.supply.impl.R
import com.tangem.core.res.R as CoreResR
import com.tangem.features.yield.supply.impl.YieldBoostStoryPreloader
import com.tangem.domain.yield.supply.models.YieldSupplyClaimOrigin
import com.tangem.domain.yield.supply.models.YieldSupplyTransactionOutcome
import com.tangem.features.yield.supply.impl.active.entity.YieldSupplyActiveContentUM
import com.tangem.features.yield.supply.impl.common.YieldSupplyCurrencyStatusResolver
import com.tangem.features.yield.supply.impl.incentives.claim.model.YieldSupplyClaimPreparer
import com.tangem.features.yield.supply.impl.incentives.claim.result.entity.YieldSupplyClaimResultUM
import com.tangem.features.yield.supply.impl.subcomponents.stopearning.model.YieldSupplyWithdrawalClaimBatching
import com.tangem.features.yield.supply.impl.common.formatter.formatApy
import com.tangem.features.yield.supply.impl.active.model.transformers.YieldSupplyActiveFeeContentTransformer
import com.tangem.features.yield.supply.impl.active.model.transformers.YieldSupplyActiveMinAmountTransformer
import com.tangem.features.yield.supply.impl.subcomponents.approve.YieldSupplyApproveComponent
import com.tangem.features.yield.supply.impl.subcomponents.stopearning.YieldSupplyStopEarningComponent
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.StringsSigns.DASH_SIGN
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.transformer.update
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.Clock
import javax.inject.Inject

@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class YieldSupplyActiveModel @Inject constructor(
    private val tangemBlogUrlBuilder: TangemBlogUrlBuilder,
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analyticsHandler: AnalyticsEventHandler,
    private val yieldSupplyGetProtocolBalanceUseCase: YieldSupplyGetProtocolBalanceUseCase,
    private val yieldSupplyGetTokenStatusUseCase: YieldSupplyGetTokenStatusUseCase,
    private val yieldSupplyClaimPreparer: YieldSupplyClaimPreparer,
    private val yieldSupplyMinAmountUseCase: YieldSupplyMinAmountUseCase,
    private val yieldSupplyGetCurrentFeeUseCase: YieldSupplyGetCurrentFeeUseCase,
    private val yieldSupplyGetMaxFeeUseCase: YieldSupplyGetMaxFeeUseCase,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val currencyStatusResolver: YieldSupplyCurrencyStatusResolver,
    private val urlOpener: UrlOpener,
    private val router: Router,
    private val yieldSupplyGetDustMinAmountUseCase: YieldSupplyGetDustMinAmountUseCase,
    private val getYieldBoostStatusUseCase: GetYieldBoostStatusUseCase,
    private val boostStoryPreloader: YieldBoostStoryPreloader,
    private val yieldSupplyClaimTracker: YieldSupplyClaimTracker,
) : Model(), YieldSupplyStopEarningComponent.ModelCallback,
    YieldSupplyApproveComponent.ModelCallback {

    private val params: YieldSupplyActiveComponent.Params = paramsContainer.require()

    val slotNavigation = SlotNavigation<YieldSupplyActiveRoute>()

    lateinit var userWallet: UserWallet

    val cryptoCurrencyStatusFlow = MutableStateFlow(
        CryptoCurrencyStatus(
            value = CryptoCurrencyStatus.Loading,
            currency = params.cryptoCurrency,
        ),
    )

    val claimResultFlow: StateFlow<YieldSupplyClaimResultUM?>
        field = MutableStateFlow<YieldSupplyClaimResultUM?>(null)

    val balanceHiddenFlow = MutableStateFlow(false)
    val transactionInProgressFlow: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val userWalletId = params.userWalletId
    private val cryptoCurrency = cryptoCurrencyStatusFlow.value.currency

    // These sheets send a transaction of a single signer, and a joint account has no request for them yet
    private val isSingleSignerFlowUnavailable = cryptoCurrency.isJoint

    private var wasClaimOfferedBeforeWithdrawal = false

    private var stopEarningDecision: Job? = null

    private var appCurrency = AppCurrency.Default

    // Banner deeplinks open portfolio screens (e.g. Onramp) for the currency, which a Money flow doesn't have
    val marketingRequest: Flow<MarketingBannerRequest?> = flowOf(
        MarketingBannerRequest(
            screen = MarketingScreen.Yield(
                networkId = params.cryptoCurrency.network.rawId,
                contractAddress = (params.cryptoCurrency as? CryptoCurrency.Token)?.contractAddress.orEmpty(),
            ),
        ).takeUnless { isHeldOutsidePortfolio() },
    )

    val uiState: StateFlow<YieldSupplyActiveContentUM>
        field = MutableStateFlow(
            YieldSupplyActiveContentUM(
                totalEarnings = stringReference("0"),
                availableBalance = null,
                providerTitle = resourceReference(R.string.yield_module_provider),
                subtitle = resourceReference(
                    id = R.string.yield_module_earn_sheet_provider_description,
                    formatArgs = wrappedList(cryptoCurrency.symbol, AAVEV3_PREFIX + cryptoCurrency.symbol),
                ),
                subtitleLink = resourceReference(R.string.common_read_more),
                notifications = persistentListOf(),
                minAmount = null,
                currentFee = null,
                feeDescription = null,
                isHighFee = false,
                minFeeDescription = null,
                onApyInfoClick = ::onApyInfoClick,
            ),
        )

    init {
        analyticsHandler.send(
            YieldSupplyAnalytics.EarnInProgressScreen(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
            ),
        )
        subscribeOnCurrencyStatusUpdates()
        subscribeOnClaimOutcome()
        loadBoostBlock()
        modelScope.launch(dispatchers.io) { boostStoryPreloader.preload() }

        modelScope.launch(dispatchers.default) {
            appCurrency = getSelectedAppCurrencyUseCase.invokeSync().getOrElse { AppCurrency.Default }
            val protocolBalance = yieldSupplyGetProtocolBalanceUseCase(
                userWalletId = userWalletId,
                cryptoCurrency = cryptoCurrency,
            ).getOrNull()

            stringReference(
                protocolBalance.format {
                    crypto(
                        symbol = AAVEV3_PREFIX + cryptoCurrency.symbol,
                        decimals = cryptoCurrency.decimals,
                    )
                },
            )
        }
    }

    fun onMarketingBannerDeeplink(deeplink: String): Boolean {
        val marketing = resolveMarketingDeeplink(deeplink)
        val route = marketing.toContextualRoute(
            userWalletId = userWalletId,
            currency = cryptoCurrency,
        ) ?: return false
        router.push(route)
        return true
    }

    override fun onDismissClick() {
        if (!transactionInProgressFlow.value) {
            slotNavigation.dismiss()
        }
    }

    override fun onTransactionProgress(inProgress: Boolean) {
        transactionInProgressFlow.update { inProgress }
    }

    override fun onStopEarningTransactionSent() {
        transactionInProgressFlow.update { false }
        exitAfterTransaction()
    }

    override fun onTransactionSent() {
        transactionInProgressFlow.update { false }
        exitAfterTransaction()
    }

    // Transaction callbacks arrive from background dispatchers, while the entry host's back handling reads its stack
    private fun exitAfterTransaction() {
        modelScope.launch(dispatchers.mainImmediate) { router.pop() }
    }

    fun onApprove() {
        if (isSingleSignerFlowUnavailable) return
        slotNavigation.activate(YieldSupplyActiveRoute.Approve)
    }

    /**
     * Where the claim cannot ride the withdrawal batch, the first withdrawal attempt with claimable rewards opens the
     * claim sheet instead: the withdrawal deactivates the module the rewards sit on. Offered once — a second tap goes
     * through to the withdrawal whatever the owner chose.
     */
    fun onStopEarning() {
        // A joint account has no claim to offer first, so its request to turn the mode off opens right away
        if (isSingleSignerFlowUnavailable || YieldSupplyWithdrawalClaimBatching.isSupported(cryptoCurrency.network)) {
            slotNavigation.activate(YieldSupplyActiveRoute.Exit)
        } else {
            offerClaimBeforeWithdrawal()
        }
    }

    private fun offerClaimBeforeWithdrawal() {
        if (stopEarningDecision?.isActive == true) return

        stopEarningDecision = modelScope.launch {
            // A stalled incentives backend must not keep the user from the withdrawal
            val claimRoute = withTimeoutOrNull(OFFER_CLAIM_TIMEOUT_MILLIS) { claimRouteBeforeWithdrawal() }
            if (claimRoute != null) {
                wasClaimOfferedBeforeWithdrawal = true
                slotNavigation.activate(claimRoute)
            } else {
                slotNavigation.activate(YieldSupplyActiveRoute.Exit)
            }
        }
    }

    private suspend fun claimRouteBeforeWithdrawal(): YieldSupplyActiveRoute.Claim? {
        if (wasClaimOfferedBeforeWithdrawal) return null

        val token = cryptoCurrency as? CryptoCurrency.Token ?: return null
        val chainId = yieldSupplyGetTokenStatusUseCase(token).getOrNull()?.chainId ?: return null
        val userAddress = cryptoCurrencyStatusFlow.value.value.networkAddress
            ?.defaultAddress
            ?.value
            ?: return null

        val isClaimInFlight = yieldSupplyClaimTracker
            .isClaimInFlight(chainId = chainId, userAddress = userAddress)
            .firstOrNull()
        if (isClaimInFlight != false) return null

        yieldSupplyClaimPreparer.loadRecommendedRewards(chainId = chainId, userAddress = userAddress) ?: return null

        return YieldSupplyActiveRoute.Claim(chainId = chainId, userAddress = userAddress)
    }

    /**
     * Skips the in-transaction guard of [onDismissClick]: the About APY sheet signs nothing, and the claim sheet
     * guards its own dismissal.
     */
    fun onUnguardedSheetDismiss() {
        slotNavigation.dismiss()
    }

    fun onClaimRewardsClick(chainId: Int, userAddress: String) {
        if (isSingleSignerFlowUnavailable) return
        slotNavigation.activate(YieldSupplyActiveRoute.Claim(chainId = chainId, userAddress = userAddress))
    }

    fun onClaimSubmitted(result: YieldSupplyClaimResultUM) {
        slotNavigation.dismiss()
        claimResultFlow.update { result }
    }

    fun onClaimResultDismiss() {
        claimResultFlow.update { null }
    }

    /**
     * Yield Mode is also opened from the main screen, Markets, For You and a deep link, so the token screen is not
     * always the one beneath it.
     */
    fun onGoToTokenClick() {
        onClaimResultDismiss()
        // Outside the portfolio (Money) the screen beneath is the account screen, not a token screen
        if (isHeldOutsidePortfolio()) {
            router.pop()
            return
        }
        // Matched by wallet and currency: the route in the stack may carry a navigation action or a market block flag
        router.popToOrReplaceCurrent(
            route = TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = cryptoCurrency),
        ) { route -> route.userWalletId == userWalletId && route.currency.id == cryptoCurrency.id }
    }

    private fun subscribeOnClaimOutcome() {
        yieldSupplyClaimTracker.outcomes
            // A claim signed on the way out was never put to the user as a transaction of its own, so its failure
            // would point at the withdrawal they did make
            .filter { it.origin == YieldSupplyClaimOrigin.ClaimSheet }
            .filter { it.userWalletId == userWalletId && it.cryptoCurrencyId == cryptoCurrency.id }
            .onEach { claimOutcome ->
                when (claimOutcome.outcome) {
                    YieldSupplyTransactionOutcome.Confirmed -> claimResultFlow.update { result ->
                        result?.copy(
                            status = YieldSupplyClaimResultUM.Status.Confirmed(
                                timestamp = Clock.System.now().toEpochMilliseconds(),
                            ),
                        )
                    }
                    // Shown even when the result was already closed: the user would not learn about it otherwise
                    YieldSupplyTransactionOutcome.Reverted -> claimResultFlow.update { result ->
                        result?.copy(status = YieldSupplyClaimResultUM.Status.Failed)
                            ?: YieldSupplyClaimResultUM(
                                status = YieldSupplyClaimResultUM.Status.Failed,
                                total = TextReference.EMPTY,
                                serviceFee = null,
                                networkFee = null,
                            )
                    }
                }
            }
            .launchIn(modelScope)
    }

    private fun onApyInfoClick() {
        val breakdown = uiState.value.apyBreakdown ?: return
        slotNavigation.activate(
            YieldSupplyActiveRoute.AboutApy(baseApy = breakdown.baseApy, rewardsApy = breakdown.rewardsApy),
        )
    }

    fun onReadMoreClick() {
        modelScope.launch {
            urlOpener.openUrl(tangemBlogUrlBuilder.build(TangemBlogUrlBuilder.Post.HowYieldModeWorks))
        }
    }

    private fun subscribeOnCurrencyStatusUpdates() {
        modelScope.launch {
            getUserWalletUseCase(params.userWalletId).fold(
                ifRight = { wallet ->
                    userWallet = wallet

                    currencyStatusResolver.observe(
                        userWalletId = params.userWalletId,
                        currency = cryptoCurrency,
                        account = params.account,
                    )
                        .distinctUntilChanged()
                        .onEach { maybeCryptoCurrency ->
                            maybeCryptoCurrency.fold(
                                ifSome = { cryptoCurrencyStatus ->
                                    cryptoCurrencyStatusFlow.update { cryptoCurrencyStatus }

                                    val protocolBalance =
                                        cryptoCurrencyStatus.value.yieldSupply?.effectiveProtocolBalance
                                            ?: yieldSupplyGetProtocolBalanceUseCase(
                                                userWalletId = userWalletId,
                                                cryptoCurrency = cryptoCurrency,
                                            ).getOrNull()

                                    loadApy()
                                    loadMinAmount()
                                    loadFees()

                                    uiState.update {
                                        it.copy(
                                            availableBalance = stringReference(
                                                protocolBalance.format {
                                                    crypto(
                                                        symbol = AAVEV3_PREFIX + cryptoCurrency.symbol,
                                                        decimals = cryptoCurrency.decimals,
                                                    )
                                                },
                                            ),
                                        )
                                    }
                                },
                                ifEmpty = {
                                    TangemLogger.w("No currency status found: ${cryptoCurrency.id}")
                                },
                            )
                        }
                        .flowOn(dispatchers.default)
                        .launchIn(modelScope)
                },
                ifLeft = { error ->
                    TangemLogger.w(error.toString())
                    return@launch
                },
            )
        }
    }

    private fun loadBoostBlock() {
        modelScope.launch(dispatchers.io) {
            val token = cryptoCurrency as? CryptoCurrency.Token ?: return@launch
            val cached = getYieldBoostStatusUseCase(userWalletId).getOrNull()
            val status = if (cached is YieldBoostStatus.Enrolled && cached.matches(token)) {
                cached
            } else {
                getYieldBoostStatusUseCase(userWalletId, forceRefresh = true).getOrNull()
            }
            if (status !is YieldBoostStatus.Enrolled || !status.matches(token)) return@launch

            val state = resolveBoostBlockState(
                qualificationEndDate = status.qualificationEndDate,
                now = Clock.System.now(),
            )
            val boostText = when (state) {
                is BoostBlockState.DaysLeft -> buildDaysLeftText(state.days)
                BoostBlockState.AwaitingPayout -> resourceReference(CoreResR.string.yield_promo_completed)
                BoostBlockState.Hidden -> return@launch
            }
            uiState.update { it.copy(boostText = boostText, onBoostClick = ::onBoostClick) }
        }
    }

    private fun onBoostClick() {
        router.push(
            StoriesFeatureEntry(
                storyId = StoryContentIds.STORY_FIRST_TIME_YIELD_PROMO.id,
                nextScreen = null,
                screenSource = "YieldActive",
                shouldMarkAsSeenOnClose = false,
            ),
        )
    }

    private fun buildDaysLeftText(daysLeft: Int): TextReference = combinedReference(
        pluralReference(
            id = CoreResR.plurals.common_days,
            count = daysLeft,
            formatArgs = wrappedList(daysLeft),
        ),
        stringReference(" "),
        resourceReference(CoreResR.string.yield_promo_left_title),
    )

    private fun YieldBoostStatus.Enrolled.matches(token: CryptoCurrency.Token): Boolean {
        val shouldIgnoreCase = BlockchainUtils.isCaseInsensitiveContractAddress(token.network.rawId)
        return contractAddress.equals(token.contractAddress, ignoreCase = shouldIgnoreCase) &&
            networkId == token.network.rawId
    }

    private fun loadApy() {
        val cryptoCurrencyToken = cryptoCurrency as? CryptoCurrency.Token ?: return
        modelScope.launch(dispatchers.default) {
            yieldSupplyGetTokenStatusUseCase(cryptoCurrencyToken).onRight { tokenStatus ->
                uiState.update {
                    it.copy(
                        apy = tokenStatus.effectiveApy.formatApy(),
                        apyBreakdown = resolveApyBreakdown(tokenStatus),
                    )
                }
            }.onLeft {
                uiState.update {
                    it.copy(
                        apy = TextReference.Str(DASH_SIGN),
                        apyBreakdown = null,
                    )
                }
                TangemLogger.e("Error loading token status")
            }
        }
    }

    private fun isHeldOutsidePortfolio(): Boolean {
        return params.account.isHeldOutsidePortfolio
    }

    private fun loadMinAmount() {
        modelScope.launch(dispatchers.default) {
            yieldSupplyMinAmountUseCase(
                userWalletId = userWalletId,
                cryptoCurrencyStatus = cryptoCurrencyStatusFlow.value,
                isHeldOutsidePortfolio = isHeldOutsidePortfolio(),
            ).onRight { minAmount ->
                val dustAmount = yieldSupplyGetDustMinAmountUseCase(
                    minAmountTokenCurrency = minAmount,
                    appCurrency = appCurrency,
                    tokenCryptoCurrencyStatus = cryptoCurrencyStatusFlow.value,
                )
                uiState.update(
                    YieldSupplyActiveMinAmountTransformer(
                        cryptoCurrencyStatus = cryptoCurrencyStatusFlow.value,
                        appCurrency = appCurrency,
                        minAmount = minAmount,
                        dustMinAmount = dustAmount,
                        analyticsHandler = analyticsHandler,
                        onApprove = ::onApprove,
                    ),
                )
            }.onLeft {
                uiState.update {
                    it.copy(
                        minAmount = TextReference.Str(DASH_SIGN),
                        feeDescription = null,
                    )
                }
            }
        }
    }

    private fun loadFees() {
        modelScope.launch(dispatchers.default) {
            val cryptoStatus = cryptoCurrencyStatusFlow.value
            val isHeldOutsidePortfolio = isHeldOutsidePortfolio()

            val currentFee = yieldSupplyGetCurrentFeeUseCase(
                userWalletId = userWalletId,
                cryptoCurrencyStatus = cryptoStatus,
                isHeldOutsidePortfolio = isHeldOutsidePortfolio,
            ).getOrNull()

            val maxFee = yieldSupplyGetMaxFeeUseCase(
                userWalletId = userWalletId,
                cryptoCurrencyStatus = cryptoStatus,
                isHeldOutsidePortfolio = isHeldOutsidePortfolio,
            ).getOrNull()

            if (currentFee != null && maxFee != null) {
                uiState.update(
                    YieldSupplyActiveFeeContentTransformer(
                        cryptoCurrencyStatus = cryptoStatus,
                        appCurrency = appCurrency,
                        feeValue = currentFee.value,
                        maxNetworkFee = maxFee,
                        analyticsHandler = analyticsHandler,
                    ),
                )
            } else {
                uiState.update {
                    it.copy(
                        currentFee = stringReference(DASH_SIGN),
                        feeDescription = null,
                        isHighFee = false,
                    )
                }
            }
        }
    }

    private companion object {
        const val AAVEV3_PREFIX = "a"
        const val OFFER_CLAIM_TIMEOUT_MILLIS = 3_000L
    }
}