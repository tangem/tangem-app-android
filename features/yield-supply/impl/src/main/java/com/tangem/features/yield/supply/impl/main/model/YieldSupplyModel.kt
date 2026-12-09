package com.tangem.features.yield.supply.impl.main.model

import arrow.core.getOrElse
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.core.navigation.Router
import com.tangem.domain.account.status.provider.NonPortfolioCurrenciesFetcher
import com.tangem.features.yield.supply.impl.common.YieldSupplyCurrencyStatusResolver
import com.tangem.utils.logging.TangemLogger
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.jointaccount.model.JointYieldSwitch
import com.tangem.domain.jointaccount.usecase.GetJointYieldSwitchUseCase
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.currency.balance.contributionOrNull
import com.tangem.domain.models.currency.hasNotSuppliedAmount
import com.tangem.domain.models.currency.isJoint
import com.tangem.domain.models.currency.shouldShowNotSuppliedNotification
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.models.yield.supply.yieldSupplySource
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.yield.supply.YieldSupplyRepository
import com.tangem.domain.yield.supply.models.YieldSupplyPendingStatus
import com.tangem.domain.yield.supply.status.YieldModuleStatusFetcher
import com.tangem.domain.yield.supply.promo.usecase.GetBoostedApyUseCase
import com.tangem.domain.yield.supply.promo.usecase.IsYieldBoostPromoEnabledForTokenUseCase
import com.tangem.domain.yield.supply.usecase.*
import com.tangem.features.yield.supply.api.YieldSupplyComponent
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.features.yield.supply.impl.R
import com.tangem.features.yield.supply.impl.YieldBoostStoryPreloader
import com.tangem.features.yield.supply.impl.common.formatter.formatApy
import com.tangem.common.ui.earn.EarnBlockUM
import com.tangem.features.yield.supply.impl.main.entity.YieldSupplyUM
import com.tangem.features.yield.supply.impl.main.experiment.GetYieldModeButtonVariantUseCase
import com.tangem.features.yield.supply.impl.main.experiment.YieldModeButtonVariant
import com.tangem.features.yield.supply.impl.main.model.converter.YieldSupplyToEarnBlockConverter
import com.tangem.features.yield.supply.impl.main.model.transformers.YieldSupplyTokenStatusSuccessTransformer
import com.tangem.utils.StringsSigns
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.transformer.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.properties.Delegates
import com.tangem.core.res.R as CoreResR

@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class YieldSupplyModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analyticsEventsHandler: AnalyticsEventHandler,
    private val router: Router,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val currencyStatusResolver: YieldSupplyCurrencyStatusResolver,
    private val singleNetworkStatusFetcher: SingleNetworkStatusFetcher,
    private val nonPortfolioCurrenciesFetcher: NonPortfolioCurrenciesFetcher,
    private val yieldModuleStatusFetcher: YieldModuleStatusFetcher,
    private val yieldSupplyGetTokenStatusUseCase: YieldSupplyGetTokenStatusUseCase,
    private val yieldSupplyIsAvailableUseCase: YieldSupplyIsAvailableUseCase,
    private val yieldSupplyActivateUseCase: YieldSupplyActivateUseCase,
    private val yieldSupplyDeactivateUseCase: YieldSupplyDeactivateUseCase,
    private val yieldSupplyEnterStatusUseCase: YieldSupplyEnterStatusUseCase,
    private val yieldSupplyRepository: YieldSupplyRepository,
    private val yieldSupplyEnterStatusFlowUseCase: YieldSupplyEnterStatusFlowUseCase,
    private val yieldSupplyPendingTracker: YieldSupplyPendingTracker,
    private val yieldSupplyMinAmountUseCase: YieldSupplyMinAmountUseCase,
    private val yieldSupplyGetDustMinAmountUseCase: YieldSupplyGetDustMinAmountUseCase,
    private val isYieldBoostPromoEnabledForTokenUseCase: IsYieldBoostPromoEnabledForTokenUseCase,
    private val getBoostedApyUseCase: GetBoostedApyUseCase,
    private val boostStoryPreloader: YieldBoostStoryPreloader,
    private val getYieldModeButtonVariantUseCase: GetYieldModeButtonVariantUseCase,
    private val getJointYieldSwitchUseCase: GetJointYieldSwitchUseCase,
) : Model(), YieldSupplyClickIntents {

    private val params = paramsContainer.require<YieldSupplyComponent.Params>()

    private val availableButtonText: TextReference by lazy {
        val isEnableButton = params.account == AccountKind.Portfolio &&
            getYieldModeButtonVariantUseCase() == YieldModeButtonVariant.TREATMENT
        resourceReference(if (isEnableButton) CoreResR.string.common_enable else CoreResR.string.common_more)
    }

    private val earnBlockConverter = YieldSupplyToEarnBlockConverter(availableButtonText = { availableButtonText })

    val uiStateLegacy: StateFlow<YieldSupplyUM>
        field = MutableStateFlow<YieldSupplyUM>(YieldSupplyUM.Initial)

    val uiState: StateFlow<EarnBlockUM?> = uiStateLegacy
        .map(earnBlockConverter::convert)
        .stateIn(modelScope, SharingStarted.Eagerly, initialValue = null)

    private val cryptoCurrency = params.cryptoCurrency
    private var appCurrency: AppCurrency = AppCurrency.Default
    var userWallet: UserWallet by Delegates.notNull()
    private var latestCryptoCurrencyStatus: CryptoCurrencyStatus? = null

    private val isFirstCryptoCurrencyStatusEmission = AtomicBoolean(true)

    init {
        checkIfYieldSupplyIsAvailable()
        modelScope.launch(dispatchers.io) { boostStoryPreloader.preload() }
    }

    private fun checkIfYieldSupplyIsAvailable() {
        modelScope.launch(dispatchers.default) {
            appCurrency = getSelectedAppCurrencyUseCase.invokeSync().getOrElse { AppCurrency.Default }
            val isAvailable = yieldSupplyIsAvailableUseCase(params.userWalletId, params.cryptoCurrency)
            if (isAvailable) {
                loadUserWalletData()
                fetchOriginAccount()
            }
        }
    }

    private suspend fun fetchOriginAccount() {
        when (params.account) {
            AccountKind.Portfolio -> {
                singleNetworkStatusFetcher(
                    params = SingleNetworkStatusFetcher.Params(
                        userWalletId = params.userWalletId,
                        network = cryptoCurrency.network,
                    ),
                )
                fetchYieldModuleStatus()
            }
            AccountKind.Money -> nonPortfolioCurrenciesFetcher.fetch(
                userWalletId = params.userWalletId,
                network = cryptoCurrency.network,
            )
        }
    }

    private suspend fun fetchYieldModuleStatus() {
        val token = cryptoCurrency as? CryptoCurrency.Token ?: return

        yieldModuleStatusFetcher(
            params = YieldModuleStatusFetcher.Params(userWalletId = params.userWalletId, tokens = setOf(token)),
        )
    }

    private fun loadUserWalletData() {
        modelScope.launch {
            getUserWalletUseCase(params.userWalletId).fold(
                ifRight = { wallet ->
                    userWallet = wallet
                    subscribeOnCurrencyStatusUpdates()
                },
                ifLeft = { error ->
                    TangemLogger.w(error.toString())
                    return@launch
                },
            )
        }
    }

    private fun subscribeOnCurrencyStatusUpdates() {
        combine(
            flow = currencyStatusResolver.observe(
                userWalletId = params.userWalletId,
                currency = cryptoCurrency,
                account = params.account,
            ),
            flow2 = yieldSupplyEnterStatusFlowUseCase(
                userWalletId = params.userWalletId,
                cryptoCurrency = cryptoCurrency,
            ),
            flow3 = observeJointYieldSwitch(),
        ) { maybeCryptoCurrency, pendingStatus, switch ->
            Triple(maybeCryptoCurrency, pendingStatus, switch)
        }
            .flowOn(dispatchers.io)
            .distinctUntilChanged()
            .onEach { (maybeCryptoCurrency, _, switch) ->
                maybeCryptoCurrency.fold(
                    ifSome = { cryptoCurrencyStatus ->
                        latestCryptoCurrencyStatus = cryptoCurrencyStatus
                        if (isFirstCryptoCurrencyStatusEmission.get()) {
                            sendInfoAboutProtocolStatus(cryptoCurrencyStatus)
                        }
                        onCryptoCurrencyStatusUpdated(cryptoCurrencyStatus, switch)
                    },
                    ifEmpty = {
                        TangemLogger.w("Unable to get crypto currency status: ${cryptoCurrency.id}")
                    },
                )
            }
            .launchIn(modelScope)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeJointYieldSwitch(): Flow<JointYieldSwitch?> {
        val token = cryptoCurrency as? CryptoCurrency.Token
        if (token == null || !token.isJoint) return flowOf(null)

        return currencyStatusResolver.observeJointAccount(userWalletId = params.userWalletId, currency = token)
            .flatMapLatest { account ->
                if (account == null) flowOf(null) else getJointYieldSwitchUseCase(account = account, token = token)
            }
            .distinctUntilChanged()
            .withIndex()
            .onEach { (index, switch) ->
                // There is no push about the result, so once a sent switch is gone its outcome is read from the network
                if (index > 0 && switch == null) fetchOriginAccount()
            }
            .map { it.value }
    }

    private suspend fun loadTokenStatus() {
        val cryptoCurrencyToken = cryptoCurrency as? CryptoCurrency.Token ?: return
        yieldSupplyGetTokenStatusUseCase(cryptoCurrencyToken)
            .onRight { tokenStatus ->
                val isPromoEnabled = isYieldBoostPromoEnabledForTokenUseCase(params.userWalletId, cryptoCurrencyToken)
                    .getOrElse { false }
                val boostedApy = if (isPromoEnabled) getBoostedApyUseCase(tokenStatus.apy) else null
                uiStateLegacy.update(
                    YieldSupplyTokenStatusSuccessTransformer(
                        tokenStatus = tokenStatus,
                        onStartEarningClick = ::onStartEarningClick,
                        onLearnMoreClick = ::onLearnMoreClick,
                        boostedApy = boostedApy,
                    ),
                )
            }.onLeft { error ->
                TangemLogger.e("Error", error)
                uiStateLegacy.update { YieldSupplyUM.Initial }
            }
    }

    override fun onStartEarningClick() {
        navigateToYieldSupplyEntry()
    }

    override fun onActiveClick() {
        navigateToYieldSupplyEntry()
    }

    override fun onLearnMoreClick() {
        router.push(
            StoriesFeatureEntry(
                storyId = StoryContentIds.STORY_FIRST_TIME_YIELD_PROMO.id,
                nextScreen = buildYieldEntryRoute(),
                screenSource = "TokenDetails",
                shouldMarkAsSeenOnClose = false,
            ),
        )
    }

    private fun navigateToYieldSupplyEntry() {
        val route = buildYieldEntryRoute() ?: return
        router.push(route)
    }

    private fun buildYieldEntryRoute(): YieldSupplyFeatureEntry? {
        val cryptoCurrencyStatus = latestCryptoCurrencyStatus ?: return null
        val apy = when (val yieldSupplyUM = uiStateLegacy.value) {
            is YieldSupplyUM.Available -> yieldSupplyUM.apy
            is YieldSupplyUM.Content -> yieldSupplyUM.apy
            else -> ""
        }
        return YieldSupplyFeatureEntry(
            userWalletId = params.userWalletId,
            cryptoCurrency = cryptoCurrencyStatus.currency,
            apy = apy,
            account = params.account,
        )
    }

    private suspend fun onCryptoCurrencyStatusUpdated(
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        jointYieldSwitch: JointYieldSwitch?,
    ) {
        when (jointYieldSwitch) {
            // The slot of the network is taken by the request, so there is nothing to offer until it is settled
            JointYieldSwitch.ENABLE_REQUESTED -> return uiStateLegacy.update { YieldSupplyUM.Unavailable }
            JointYieldSwitch.ENABLING -> return uiStateLegacy.update { YieldSupplyUM.Processing.Enter }
            JointYieldSwitch.DISABLING -> return uiStateLegacy.update { YieldSupplyUM.Processing.Exit }
            null -> Unit
        }

        val isCryptoCurrencyStatusFromCache = cryptoCurrencyStatus.value.sources.networkSource != StatusSource.ACTUAL
        val isProcessing = uiStateLegacy.value is YieldSupplyUM.Processing
        if (isCryptoCurrencyStatusFromCache && isProcessing) {
            return
        }

        val pendingStatus = yieldSupplyEnterStatusUseCase(
            userWalletId = userWallet.walletId,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
        ).getOrNull()

        if (pendingStatus != null) {
            showProcessing(pendingStatus)
        } else {
            loadStatus(cryptoCurrencyStatus)
        }
    }

    private fun showProcessing(status: YieldSupplyPendingStatus) {
        uiStateLegacy.update {
            when (status) {
                is YieldSupplyPendingStatus.Enter -> YieldSupplyUM.Processing.Enter
                is YieldSupplyPendingStatus.Exit -> YieldSupplyUM.Processing.Exit
            }
        }
    }

    private suspend fun loadStatus(cryptoCurrencyStatus: CryptoCurrencyStatus) {
        val yieldSupplyStatus = cryptoCurrencyStatus.value.yieldSupply
        if (yieldSupplyStatus?.isActive == true) {
            loadActiveState(
                cryptoCurrencyStatus = cryptoCurrencyStatus,
                yieldSupplyStatus = yieldSupplyStatus,
            )
        } else {
            loadTokenStatus()
        }
    }

    private suspend fun loadActiveState(
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        yieldSupplyStatus: YieldSupplyStatus,
    ) {
        val cryptoCurrencyToken = cryptoCurrency as? CryptoCurrency.Token ?: return
        val shouldShowWarningIcon = !yieldSupplyStatus.isAllowedToSpend
        val isShowInfoIconPrevState = when (val state = uiStateLegacy.value) {
            is YieldSupplyUM.Content -> state.shouldShowInfoIcon
            else -> false
        }
        if (!yieldSupplyStatus.isAllowedToSpend) {
            analyticsEventsHandler.send(
                YieldSupplyAnalytics.NoticeApproveNeeded(
                    token = cryptoCurrency.symbol,
                    blockchain = cryptoCurrency.network.name,
                ),
            )
        }
        yieldSupplyGetTokenStatusUseCase(cryptoCurrencyToken)
            .onRight { tokenStatus ->
                uiStateLegacy.update {
                    YieldSupplyUM.Content(
                        title = resourceReference(
                            R.string.yield_module_token_details_earn_notification_earning_on_your_balance_title,
                        ),
                        subtitle = resourceReference(
                            R.string.yield_module_token_details_earn_notification_earning_on_your_balance_subtitle,
                        ),
                        rewardsApy = combinedReference(
                            resourceReference(
                                R.string.yield_module_token_details_earn_notification_apy,
                            ),
                            stringReference(StringsSigns.WHITE_SPACE),
                            tokenStatus.effectiveApy.formatApy(),
                        ),
                        onClick = ::onActiveClick,
                        shouldShowWarningIcon = shouldShowWarningIcon,
                        shouldShowInfoIcon = isShowInfoIconPrevState,
                        apy = tokenStatus.effectiveApy.toString(),
                    )
                }
                computeAndApplyShowInfoIcon(cryptoCurrencyStatus)
            }.onLeft { t ->
                TangemLogger.e("Error", t)
                uiStateLegacy.update {
                    YieldSupplyUM.Content(
                        title = resourceReference(
                            R.string.yield_module_token_details_earn_notification_earning_on_your_balance_title,
                        ),
                        subtitle = resourceReference(
                            R.string.yield_module_token_details_earn_notification_earning_on_your_balance_subtitle,
                        ),
                        rewardsApy = TextReference.EMPTY,
                        onClick = ::onActiveClick,
                        shouldShowWarningIcon = shouldShowWarningIcon,
                        shouldShowInfoIcon = isShowInfoIconPrevState,
                        apy = "",
                    )
                }
                computeAndApplyShowInfoIcon(cryptoCurrencyStatus)
            }
    }

    private fun computeAndApplyShowInfoIcon(cryptoCurrencyStatus: CryptoCurrencyStatus) {
        modelScope.launch(dispatchers.default) {
            val isShowInfoIcon = if (cryptoCurrencyStatus.hasNotSuppliedAmount()) {
                val minAmount = yieldSupplyMinAmountUseCase(
                    userWalletId = userWallet.walletId,
                    cryptoCurrencyStatus = cryptoCurrencyStatus,
                    isHeldOutsidePortfolio = params.account.isHeldOutsidePortfolio,
                ).getOrNull()
                if (minAmount != null) {
                    val dustAmount = yieldSupplyGetDustMinAmountUseCase(
                        minAmountTokenCurrency = minAmount,
                        appCurrency = appCurrency,
                        tokenCryptoCurrencyStatus = cryptoCurrencyStatus,
                    )
                    cryptoCurrencyStatus.shouldShowNotSuppliedNotification(dustAmount)
                } else {
                    false
                }
            } else {
                false
            }
            uiStateLegacy.update { state ->
                when (state) {
                    is YieldSupplyUM.Content -> state.copy(shouldShowInfoIcon = isShowInfoIcon)
                    else -> state
                }
            }
        }
    }

    private fun sendInfoAboutProtocolStatus(cryptoCurrencyStatus: CryptoCurrencyStatus) {
        // The backend announces the Yield Mode of a joint account itself, once the operation that switches it is executed
        if (cryptoCurrency.isJoint) return
        val token = cryptoCurrency as? CryptoCurrency.Token ?: return
        val address = cryptoCurrencyStatus.value.networkAddress?.defaultAddress?.value ?: return

        // Only mirror a status the chain actually confirmed. A cached one can be stale and an absent one says
        // nothing, and either would announce a state the chain does not have.
        if (cryptoCurrencyStatus.value.sources.networkSource != StatusSource.ACTUAL) return
        // The yield status comes from the Yield Module position, which has its own freshness
        val yieldSupplySource = cryptoCurrencyStatus.value.yieldSupplySource
        if (yieldSupplySource != null && yieldSupplySource != StatusSource.ACTUAL) return
        // Read the raw position, as `yieldSupply` hides an inactive one. `initialized` is never reset on-chain, so an
        // inactive initialized token was entered and left, while an uninitialized one was never entered
        val position = cryptoCurrencyStatus.value.contributionOrNull<YieldSupplyContribution>()?.status ?: return
        if (!position.isActive && !position.isInitialized) return

        modelScope.launch(dispatchers.default) {
            // Activation dispatches the backend relayer, which deposits the same funds as a yield transaction
            // the user may still have in flight. Announcing it mid-flight makes the two race for the same
            // balance, and the loser reverts. The pending tracker owns the announcement in that case. The
            // pending marker alone is not enough: it is cleared once the module turns active, which happens
            // before the enter transaction itself has settled.
            val hasPendingYieldOperation =
                yieldSupplyPendingTracker.hasPendingDeposit(userWallet.walletId, token.id) ||
                    yieldSupplyRepository.getTokenProtocolPendingStatus(userWallet.walletId, token) != null
            if (hasPendingYieldOperation) return@launch

            isFirstCryptoCurrencyStatusEmission.set(false)

            if (position.isActive) {
                yieldSupplyActivateUseCase(
                    userWalletId = userWallet.walletId,
                    cryptoCurrency = token,
                    address = address,
                )
            } else {
                yieldSupplyDeactivateUseCase(token, address)
            }
        }
    }
}