package com.tangem.features.tangempay.account

import androidx.compose.runtime.Stable
import arrow.core.Either
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.res.R
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig.ShowRefreshState
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.account.*
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.tangempay.TangemPayDetailsInitialRoute
import com.tangem.domain.models.wallet.isColdWallet
import com.tangem.domain.tangempay.TangemPayCurrencyFactory
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.model.TangemPayTopUpData
import com.tangem.domain.tangempay.repository.KycAdditionalInfoPopupStore
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.repository.TangemPayWithdrawRepository
import com.tangem.domain.moneyaccount.usecase.RenewTangemPaySessionUseCase
import com.tangem.domain.tangempay.usecase.*
import com.tangem.domain.tangempay.usecase.bankofframp.FindActiveBankOfframpOrderUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.AccountType
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.NoticeState
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.KycAdditionalInfoAccount
import com.tangem.domain.tangempay.model.TangemPayTxHistoryItem
import com.tangem.domain.tangempay.utils.isKycAdditionalInfoActionRequired
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.account.cashback.TangemPayCashbackController
import com.tangem.features.tangempay.account.cashback.withCashback
import com.tangem.features.tangempay.addfunds.AddFundsListener
import com.tangem.features.tangempay.card.delivery.TangemPayDeliveryLineLoader
import com.tangem.features.tangempay.common.*
import com.tangem.features.tangempay.common.kyc.KycAdditionalInfoNotice
import com.tangem.features.tangempay.components.TangemPayDetailsContainerComponent
import com.tangem.features.tangempay.multichain.choosenetwork.ChooseNetworkListener
import com.tangem.features.tangempay.multichain.shouldUseChooseNetwork
import com.tangem.features.tangempay.txhistory.TangemPayTxHistoryUiActions
import com.tangem.features.tangempay.txhistory.TangemPayTxHistoryUpdateListener
import com.tangem.features.tangempay.withdraw.buildWithdrawSwapRoute
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.transformer.update
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList", "LargeClass", "TooManyFunctions")
@Stable
@ModelScoped
internal class TangemPayDetailsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analytics: AnalyticsEventHandler,
    private val router: Router,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val uiMessageSender: UiMessageSender,
    private val txHistoryUpdateListener: TangemPayTxHistoryUpdateListener,
    private val tangemPayWithdrawRepository: TangemPayWithdrawRepository,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val renewTangemPaySessionUseCase: RenewTangemPaySessionUseCase,
    private val onboardingRepository: OnboardingRepository,
    private val getCustomerOffers: GetCustomerOffersUseCase,
    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private val getBankCredentialsUseCase: GetBankCredentialsUseCase,
    private val findActiveBankOfframpOrderUseCase: FindActiveBankOfframpOrderUseCase,
    private val dismissVirtualAccountOrderFailureUseCase: DismissVirtualAccountOrderFailureUseCase,
    private val paySupportRouting: PaySupportRouting,
    getUserWalletUseCase: GetUserWalletUseCase,
    cashbackControllerFactory: TangemPayCashbackController.Factory,
    tangemPayCurrencyFactory: TangemPayCurrencyFactory,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
    kycAdditionalInfoPopupStore: KycAdditionalInfoPopupStore,
    deliveryLineLoader: TangemPayDeliveryLineLoader,
) : Model(),
    TangemPayTxHistoryUiActions,
    TangemPayDetailIntents,
    AddFundsListener,
    ChooseNetworkListener {

    private val params: TangemPayDetailsContainerComponent.Params = paramsContainer.require()

    private val currentStatus = MutableStateFlow(params.initialStatus)

    private val userWalletId
        get() = currentStatus.value.userWalletId

    val cryptoCurrency: CryptoCurrency.Token = tangemPayCurrencyFactory.create(userWalletId)

    private val stateFactory = TangemPayDetailsStateFactory(
        onBack = router::pop,
        onOpenMenu = ::onOpenMenu,
        intents = this,
        isColdWallet = getUserWalletUseCase(userWalletId).getOrNull()?.isColdWallet == true,
    )

    private val baseState = MutableStateFlow(
        when {
            params.initialStatus.value is PaymentAccountStatusValue.Deactivated -> {
                stateFactory.getDeactivatedState(
                    params.initialStatus.value as PaymentAccountStatusValue.Deactivated,
                )
            }
            else -> stateFactory.getLoadingState()
        },
    )

    private val cashback = cashbackControllerFactory.create(scope = modelScope, accountStatus = currentStatus)

    val uiState: StateFlow<TangemPayDetailsUM> = combine(
        flow = baseState,
        flow2 = cashback.state,
        flow3 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
        flow4 = deliveryLineLoader.observe(currentStatus),
    ) { state, cashbackState, isBalanceHidden, deliveryLines ->
        state.withCashback(cashbackState)
            .withDeliveryLinesIfEnabled(deliveryLines)
            .copy(isBalanceHidden = isBalanceHidden)
    }.stateIn(modelScope, SharingStarted.Eagerly, baseState.value)

    private val refreshStateJobHolder = JobHolder()

    val bottomSheetNavigation: SlotNavigation<TangemPayDetailsNavigation> = SlotNavigation()

    private var shownTiersBanner: TangemPayTiersBannerType? = null
    private var isDeliveryBannerShown = false
    private var isCardIssueFailedBannerDismissed = false

    private val isInitialRouteHandled = MutableStateFlow(false)
    private val hasScreenStarted = MutableStateFlow(false)

    private val kycAdditionalInfoNotice = KycAdditionalInfoNotice(
        account = KycAdditionalInfoAccount(userWalletId = userWalletId, accountType = AccountType.PAYMENT),
        popupStore = kycAdditionalInfoPopupStore,
        analytics = analytics,
        uiMessageSender = uiMessageSender,
        isOpenedFromPush = params.isOpenedFromKycPush,
        onProvideInformation = ::openKyc,
        onContactSupport = ::sendFeatureIsBetaSupportEmail,
    )

    init {
        analytics.send(
            TangemPayAnalyticsEvents.MainScreenOpened(
                additionalVerificationNotice = NoticeState.of(isRequired = isInitialKycAdditionalInfoRequired()),
            ),
        )

        paymentAccountStatusSupplier.invoke(userWalletId)
            .onEach { status -> currentStatus.update { status } }
            .map { it.value }
            .onEach { state ->
                sendTiersAnalytics(state)
                if (state !is PaymentAccountStatusValue.Error.CardIssueFailed) {
                    isCardIssueFailedBannerDismissed = false
                }
                when (state) {
                    is PaymentAccountStatusValue.Deactivated -> {
                        baseState.update { stateFactory.getDeactivatedState(state) }
                        handleInitialRoute()
                    }
                    is PaymentAccountStatusValue.Loaded -> {
                        baseState.update { stateFactory.getLoadedState(state) }
                        sendDeliveryBannerAnalytics()
                        handleInitialRoute()
                    }
                    is PaymentAccountStatusValue.Error.CardIssueFailed -> baseState.update {
                        stateFactory.getCardIssueFailedState(
                            status = state,
                            isBannerDismissed = isCardIssueFailedBannerDismissed,
                        )
                    }
                    else -> baseState.update { stateFactory.getLoadingState() }
                }
                handleKycAdditionalInfo(state)
            }
            .launchIn(modelScope)
    }

    @RemoveWithToggle(
        toggleName = "AND_20269_PAY_PLASTIC_DELIVERY_DATE_ENABLED",
        description = "apply withDeliveryLines always, drop the old banner description from the factory",
    )
    private fun TangemPayDetailsUM.withDeliveryLinesIfEnabled(
        deliveryLines: Map<String, TextReference>,
    ): TangemPayDetailsUM {
        return if (tangemPayFeatureToggles.isPlasticDeliveryDateEnabled) withDeliveryLines(deliveryLines) else this
    }

    private fun isInitialKycAdditionalInfoRequired(): Boolean =
        (params.initialStatus.value as? PaymentAccountStatusValue.Loaded)?.isKycAdditionalInfoActionRequired == true

    private suspend fun handleKycAdditionalInfo(state: PaymentAccountStatusValue) {
        val isRequired = when (state) {
            is PaymentAccountStatusValue.Loaded -> state.isKycAdditionalInfoActionRequired
            is PaymentAccountStatusValue.Deactivated,
            is PaymentAccountStatusValue.Error.CardIssueFailed,
            -> false
            else -> return
        }
        kycAdditionalInfoNotice.onStatus(
            isRequired = isRequired,
            isPopupAllowed = params.initialRoute == TangemPayDetailsInitialRoute.ACCOUNT_DETAILS,
        )
    }

    private fun handleInitialRoute() {
        if (isInitialRouteHandled.value) return

        isInitialRouteHandled.update { true }

        when (params.initialRoute) {
            TangemPayDetailsInitialRoute.ACCOUNT_DETAILS -> Unit
            TangemPayDetailsInitialRoute.ADD_FUNDS -> modelScope.launch {
                hasScreenStarted.first { it }
                openAddFunds()
            }
            TangemPayDetailsInitialRoute.VA_ONRAMP,
            TangemPayDetailsInitialRoute.VA_ONRAMP_DETAILS,
            -> openBankTransferOnramp()
            TangemPayDetailsInitialRoute.CURRENT_PLAN -> openCurrentPlan()
            TangemPayDetailsInitialRoute.CHANGE_PLAN -> openChangePlan()
            TangemPayDetailsInitialRoute.CASHBACK -> openCashback()
            TangemPayDetailsInitialRoute.ORDER_CARD -> openOrderCard()
        }
    }

    fun onStart() {
        hasScreenStarted.value = true
        onRefreshSwipe(refreshState = ShowRefreshState(false))
    }

    override fun onClickAddFunds() {
        analytics.send(TangemPayAnalyticsEvents.AddFundsClicked())
        openAddFunds()
    }

    override fun onClickWithdraw() {
        analytics.send(TangemPayAnalyticsEvents.WithdrawClicked())
        if (isBankOfframpAvailable()) {
            modelScope.launch { openWithdrawHubUnlessOrderInFlight() }
            return
        }
        if (currentStatus.value.networksOrNull().orEmpty().firstDepositAddress() == null) {
            showBottomSheetError(TangemPayDetailsErrorType.ServiceUnavailable)
            return
        }
        modelScope.launch {
            val hasActiveWithdrawal = tangemPayWithdrawRepository.hasWithdrawOrder(userWalletId)
            if (hasActiveWithdrawal) {
                showBottomSheetError(TangemPayDetailsErrorType.WithdrawInProgress)
            } else {
                openWithdraw()
            }
        }
    }

    /**
     * The hub only makes sense while a bank transfer is on offer: without the channel it would hold a single
     * option, so an account the backend does not list the channel for goes straight to the swap.
     *
     * The channel is not persisted with the status, so it is still unknown right after a cold start — while the
     * screen is served from the cache — and Withdraw leads to the swap until the fetcher has read the channels.
     */
    private fun isBankOfframpAvailable(): Boolean =
        currentStatus.value.ifLoadedOrNull { it.isBankOfframpAvailable } == true

    private suspend fun openWithdrawHubUnlessOrderInFlight() {
        // The backend refuses a second bank order while one is live, so the hub is gated on the lookup. A lookup
        // that itself fails must not take withdrawals away — the backend still refuses the order on Send.
        val activeOrder = findActiveBankOfframpOrderUseCase(userWalletId)
            .onLeft { error ->
                TangemLogger.withTag("TangemPayDetailsModel")
                    .e("Failed to look up an active bank off-ramp order: $error")
            }
            .getOrNull()

        if (activeOrder == null) {
            openWithdrawHub()
        } else {
            showBottomSheetError(TangemPayDetailsErrorType.WithdrawInProgress)
        }
    }

    private fun openAddFunds() {
        val status = currentStatus.value
        val balance = status.balanceOrNull()
        val depositAddress = status.networksOrNull().orEmpty().firstDepositAddress()
        if (balance == null || depositAddress == null || !status.value.canAddFunds) {
            showBottomSheetError(TangemPayDetailsErrorType.Receive)
            return
        }
        bottomSheetNavigation.activate(
            TangemPayDetailsNavigation.AddFunds(
                walletId = userWalletId,
                fiatBalance = balance.fiatBalance.availableBalance,
                cryptoBalance = status.value.availableForWithdrawalOrZero,
                depositAddress = depositAddress,
                cryptoCurrency = cryptoCurrency,
                virtualAccountOnramp = status.ifLoadedOrNull { it.virtualAccount },
            ),
        )
    }

    private fun openWithdraw() {
        val balance = currentStatus.value.balanceOrNull()
        if (balance == null) {
            showBottomSheetError(TangemPayDetailsErrorType.Withdraw)
            return
        }
        router.push(buildWithdrawSwapRoute(userWalletId = userWalletId, cryptoCurrency = cryptoCurrency))
    }

    private fun openWithdrawHub() {
        if (currentStatus.value.balanceOrNull() == null) {
            showBottomSheetError(TangemPayDetailsErrorType.Withdraw)
            return
        }
        router.push(TangemPayAccountDetailsInnerRoute.WithdrawHub)
    }

    override fun onContactSupportClicked() {
        sendFeatureIsBetaSupportEmail(paySupportContext = trackSupportRequest(PaySupportSource.PAY_MAIN_MENU))
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    fun onBankingDetailsSupportClicked() {
        sendFeatureIsBetaSupportEmail(paySupportContext = trackSupportRequest(PaySupportSource.VIRTUAL_ACCOUNT_ERROR))
    }

    private fun trackSupportRequest(source: PaySupportSource): PaySupportContext {
        val paySupportContext = paySupportRouting.context(source = source, status = currentStatus.value.value)
        analytics.send(paySupportContext.toRequestSupportEvent())
        return paySupportContext
    }

    private fun sendFeatureIsBetaSupportEmail(paySupportContext: PaySupportContext? = null) {
        val customerId = currentStatus.value.customerId ?: return
        modelScope.launch {
            sendFeedbackEmailUseCase.invoke(
                type = FeedbackEmailType.TangemPay.FeatureIsBeta(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = customerId,
                ),
                paySupportContext = paySupportContext,
            ).onLeft { error -> openPaySupportAddress(error = error, paySupportContext = paySupportContext) }
        }
    }

    private fun openPaySupportAddress(error: NoMailAppError, paySupportContext: PaySupportContext?) {
        val sourceId = paySupportContext?.source?.id ?: return
        bottomSheetNavigation.activate(
            TangemPayDetailsNavigation.PaySupportAddress(
                address = error.address,
                sourceId = sourceId,
                logsPath = error.attachment?.path,
            ),
        )
    }

    override fun onCardIssueFailedBannerDismissed() {
        isCardIssueFailedBannerDismissed = true
        val status = currentStatus.value.value
        if (status is PaymentAccountStatusValue.Error.CardIssueFailed) {
            baseState.update { stateFactory.getCardIssueFailedState(status = status, isBannerDismissed = true) }
        }
    }

    override fun onBankTransferOnrampFailedBannerDismissed() {
        modelScope.launch { dismissVirtualAccountOrderFailureUseCase(userWalletId) }
    }

    override fun onProvideKycInformationClick() {
        kycAdditionalInfoNotice.onBannerProvideInformationClick()
    }

    private fun openKyc() {
        router.push(
            KycFeatureEntry(
                userWalletId = userWalletId,
                origin = KycOrigin(source = KycSource.ADDITIONAL_INFO, kycCase = null),
            ),
        )
    }

    override fun onCardIssueFailedSupportClick() {
        val paySupportContext = trackSupportRequest(PaySupportSource.PAY_MAIN_FAILED_TO_ISSUE_BANNER)
        val customerId = currentStatus.value.customerId ?: return
        modelScope.launch {
            sendFeedbackEmailUseCase.invoke(
                type = FeedbackEmailType.TangemPay.FailedIssueCard(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = customerId,
                ),
                paySupportContext = paySupportContext,
            ).onLeft { error -> openPaySupportAddress(error = error, paySupportContext = paySupportContext) }
        }
    }

    override fun onRefreshSwipe(refreshState: ShowRefreshState) {
        cashback.refresh()
        modelScope.launch {
            baseState.update(TangemPayDetailsRefreshTransformer(isRefreshing = refreshState.value))
            paymentAccountStatusFetcher.invoke(userWalletId)
            txHistoryUpdateListener.triggerUpdate()
            baseState.update(TangemPayDetailsRefreshTransformer(isRefreshing = false))
        }.saveIn(refreshStateJobHolder)
    }

    private fun onOpenMenu() {
        analytics.send(TangemPayAnalyticsEvents.CardSettingsClicked())
    }

    override fun onClickSwap(data: TangemPayTopUpData) {
        analytics.send(TangemPayAnalyticsEvents.SwapClicked())
        bottomSheetNavigation.dismiss()
        router.push(
            SwapFeatureEntry(
                fromCryptoCurrency = data.currency,
                userWalletId = data.walletId,
                screenSource = AnalyticsParam.ScreensSources.TangemPay.value,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.TO,
                accountFlow = AccountFlow.TopUp,
            ),
        )
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    override fun onBankingDetailsLoadFailed(productInstanceId: String) {
        showVaBankingDetailsError(productInstanceId)
    }

    private fun openBankTransferOnramp() {
        when (val onramp = currentStatus.value.ifLoadedOrNull { it.virtualAccount }) {
            null,
            VirtualAccountOnramp.Processing,
            -> Unit
            is VirtualAccountOnramp.Available -> if (tangemPayFeatureToggles.isBankDetailsScreenLoadingEnabled) {
                router.push(TangemPayAccountDetailsInnerRoute.BankTransferOnrampDetails())
            } else {
                fetchVirtualAccountBankingDetails(onramp)
            }
            VirtualAccountOnramp.Eligible,
            VirtualAccountOnramp.Failed,
            -> router.push(TangemPayAccountDetailsInnerRoute.BankTransferOnrampOnboarding)
        }
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private fun fetchVirtualAccountBankingDetails(onramp: VirtualAccountOnramp.Available) {
        modelScope.launch {
            getBankCredentialsUseCase(userWalletId = userWalletId, productInstanceId = onramp.productInstanceId)
                .onRight(::onShowVirtualAccountRequisites)
                .onLeft { showVaBankingDetailsError(onramp.productInstanceId) }
        }
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    fun showVaBankingDetailsError(productInstanceId: String) {
        analytics.send(TangemPayAnalyticsEvents.VaDetailsErrorShowed())
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(
            TangemPayDetailsNavigation.VaBankingDetailsError(productInstanceId = productInstanceId),
        )
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    suspend fun retryBankCredentials(productInstanceId: String): Either<TangemPayApiError, Unit> =
        getBankCredentialsUseCase(userWalletId = userWalletId, productInstanceId = productInstanceId)
            .map(::onVaBankingDetailsResolved)

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private fun onVaBankingDetailsResolved(bankCredentials: BankCredentials) {
        // Bank credentials just loaded on retry — show the requisites straight away ([REDACTED_TASK_KEY]),
        // instead of the intro deposit sheet that would need another "Show details" tap.
        onShowVirtualAccountRequisites(bankCredentials)
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    fun onShowVirtualAccountRequisites(bankCredentials: BankCredentials) {
        bottomSheetNavigation.dismiss()
        router.push(TangemPayAccountDetailsInnerRoute.BankTransferOnrampDetails(bankCredentials))
    }

    override fun onClickReceive(data: TangemPayTopUpData) {
        analytics.send(TangemPayAnalyticsEvents.ReceiveFundsClicked())
        bottomSheetNavigation.dismiss()
        val networks = currentStatus.value.networksOrNull().orEmpty()
        if (shouldUseChooseNetwork(networks)) {
            bottomSheetNavigation.activate(TangemPayDetailsNavigation.ChooseNetwork(walletId = data.walletId))
        } else {
            val config = TokenReceiveConfig(
                shouldShowWarning = true,
                cryptoCurrency = data.currency,
                userWalletId = data.walletId,
                shouldShowMemoDisclaimer = false,
                receiveAddress = data.receiveAddress,
            )
            bottomSheetNavigation.activate(TangemPayDetailsNavigation.Receive(config))
        }
    }

    override fun onDismissAddFunds() {
        bottomSheetNavigation.dismiss()
    }

    override fun onSelectAvailable(networkRawId: String) {
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(
            TangemPayDetailsNavigation.PaymentReceive(walletId = userWalletId, networkRawId = networkRawId),
        )
    }

    override fun onSelectDisabled() {
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(TangemPayDetailsNavigation.OtherNetworks)
    }

    /**
     * Both sheets share the single bottom-sheet slot, so opening "Other networks" replaced the
     * "Choose network" sheet it was opened from instead of stacking on top of it. Closing it therefore has to
     * bring that sheet back explicitly — otherwise the user is dropped all the way out to the account screen.
     */
    fun onOtherNetworksDismiss() {
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(TangemPayDetailsNavigation.ChooseNetwork(walletId = userWalletId))
    }

    override fun onDismiss() {
        bottomSheetNavigation.dismiss()
    }

    override fun onTransactionClick(item: TangemPayTxHistoryItem) {
        val (type, status) = when (item) {
            is TangemPayTxHistoryItem.Collateral -> "collateral" to "unknown"
            is TangemPayTxHistoryItem.Fee -> "fee" to "unknown"
            is TangemPayTxHistoryItem.Payment -> "payment" to "unknown"
            is TangemPayTxHistoryItem.Spend -> "spend" to item.status.name.lowercase()
        }
        analytics.send(
            TangemPayAnalyticsEvents.TransactionInListClicked(
                product = TangemPayAnalyticsEvents.Product.CARD,
                type = type,
                status = status,
            ),
        )
        bottomSheetNavigation.activate(
            configuration = TangemPayDetailsNavigation.TransactionDetails(
                transaction = item,
                isBalanceHidden = uiState.value.isBalanceHidden,
                userWalletId = userWalletId,
                customerId = currentStatus.value.customerId,
            ),
        )
    }

    override fun onClickCurrentPlan(tariffPlan: TangemPayTariffPlanState) {
        analytics.send(TangemPayAnalyticsEvents.Tiers.CurrentPlanClicked())
        router.push(TangemPayAccountDetailsInnerRoute.CurrentPlan(tariffPlan))
    }

    private fun openCurrentPlan() {
        val tariffPlan = currentStatus.value.tariffPlanState ?: return
        router.push(TangemPayAccountDetailsInnerRoute.CurrentPlan(tariffPlan))
    }

    private fun openChangePlan() {
        if (currentStatus.value.tariffPlan == null) return
        router.push(TangemPayAccountDetailsInnerRoute.SelectPlan)
    }

    private fun openCashback() {
        currentStatus.value.ifLoadedOrNull { router.push(TangemPayAccountDetailsInnerRoute.Cashback) }
    }

    private fun openOrderCard() {
        currentStatus.value.ifLoadedOrNull { router.push(TangemPayAccountDetailsInnerRoute.OrderCard()) }
    }

    override fun onCardClick(cardId: String) {
        analytics.send(TangemPayAnalyticsEvents.CardIconClicked())
        router.push(TangemPayAccountDetailsInnerRoute.CardDetails(cardId = cardId))
    }

    override fun onActivateCardClick(cardId: String) {
        analytics.send(TangemPayAnalyticsEvents.Plastic.ActivateCardBannerButtonClicked())
        router.push(
            TangemPayAccountDetailsInnerRoute.CardDetails(cardId = cardId, shouldOpenActivation = true),
        )
    }

    override fun onAddCardClick(tariffState: TangemPayTariffPlanState?) {
        analytics.send(TangemPayAnalyticsEvents.AddExtraCardClicked())
        modelScope.launch {
            val offers = getCustomerOffers.cardIssueOffers(userWalletId).getOrNull()

            if (offers?.hasAny == true) {
                router.push(TangemPayAccountDetailsInnerRoute.OrderCard())
            } else {
                uiMessageSender.send(createNoAvailableOffersMessage(tariffState))
            }
        }
    }

    private fun createNoAvailableOffersMessage(tariffState: TangemPayTariffPlanState?) =
        if (tariffState != null && tariffState.tariff.plan.isBasicTier) {
            TangemPayMessagesFactory.createMaximumCardsForPlanIssuedMessage(
                onUpgradeClick = { onClickCurrentPlan(tariffState) }
                    .takeIf { !tariffState.isPlanTransitioningState },
            )
        } else {
            TangemPayMessagesFactory.createMaximumCardsIssuedMessage()
        }

    override fun onRenewSession() {
        baseState.update(TangemPayMessageBannerTransformer(shouldShowProgress = true))
        modelScope.launch {
            renewTangemPaySessionUseCase(userWalletId)
                .onRight {
                    baseState.update(TangemPayMessageBannerTransformer(shouldShowProgress = false))
                }
                .onLeft {
                    uiMessageSender.send(SnackbarMessage(resourceReference(R.string.common_error)))
                    baseState.update(TangemPayMessageBannerTransformer(shouldShowProgress = false))
                }
        }
    }

    override fun onRemoveAccount() {
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(R.string.tangempay_remove_account_alert_title),
                message = resourceReference(R.string.tangempay_remove_account_alert_description),
                firstActionBuilder = {
                    EventMessageAction(
                        isWarning = true,
                        title = resourceReference(R.string.tangempay_remove_account),
                        onClick = ::removeAccount,
                    )
                },
                secondActionBuilder = { cancelAction() },
            ),
        )
    }

    private fun removeAccount() {
        analytics.send(TangemPayAnalyticsEvents.KycCancelled(source = KycSource.REMOVE_ACCOUNT, kycCase = null))
        modelScope.launch {
            onboardingRepository.disableTangemPay(userWalletId)
                .onRight {
                    paymentAccountStatusFetcher.invoke(userWalletId)
                    router.pop()
                }
                .onLeft {
                    uiMessageSender.send(SnackbarMessage(resourceReference(R.string.common_error)))
                }
        }
    }

    private fun showBottomSheetError(type: TangemPayDetailsErrorType) {
        uiMessageSender.send(message = TangemPayMessagesFactory.createErrorMessage(errorType = type))
    }

    private fun sendDeliveryBannerAnalytics() {
        val banner = baseState.value.balanceBlockState.cardsBlockState?.progressBanner
        val isShown = banner is CardsProgressBannerUM.Delivering ||
            banner is CardsProgressBannerUM.DeliveringMultiple ||
            banner is CardsProgressBannerUM.PlasticIssuing

        if (isShown == isDeliveryBannerShown) return
        isDeliveryBannerShown = isShown

        if (isShown) analytics.send(TangemPayAnalyticsEvents.Plastic.CardInTransitBannerShowed())
    }

    private fun sendTiersAnalytics(state: PaymentAccountStatusValue) {
        val tariffPlan = when (state) {
            is PaymentAccountStatusValue.Loaded -> state.tariffPlan
            else -> null
        }
        val banner = tariffPlan?.let { TangemPayTiersBannerType.fromPlan(it) }

        if (banner == shownTiersBanner) return
        shownTiersBanner = banner

        val event = when (banner) {
            TangemPayTiersBannerType.TopUpForTierUpgrade -> {
                TangemPayAnalyticsEvents.Tiers.TopUpBannerForPlusShowed()
            }
            TangemPayTiersBannerType.TierSystemDowngrade -> {
                TangemPayAnalyticsEvents.Tiers.PlusCardsClosureWarningBannerShowed()
            }
            null -> null
        }

        event?.let { analytics.send(it) }
    }
}